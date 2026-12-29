# Penjaga Anak — Rancangan Lengkap Aplikasi Kontrol Orang Tua Android (Anak SD)

> **Versi dokumen:** 2.0 (diperkuat)
> **Status:** Spesifikasi rancangan, siap dipakai sebagai acuan tunggal pengembangan
> **Platform:** Android (Kotlin + Jetpack Compose), backend Supabase, biaya nol
> **Target pengguna:** Orang tua anak usia Sekolah Dasar, HP anak Android 8.0+

---

## 0. Cara Memakai Dokumen Ini

Dokumen ini adalah **satu-satunya sumber kebenaran** (single source of truth) untuk proyek.
Aturan main:

1. Setiap fitur baru wajib merujuk ke bagian di dokumen ini. Jika tidak ada rujukannya, buat perubahan dokumen dulu (ADR — lihat Lampiran B), baru kode.
2. Keputusan yang sudah ditandai **"Keputusan Final"** tidak diubah tanpa alasan kuat dan dicatat sebagai ADR baru.
3. Bagian **Non-Goals** (1.5) sama pentingnya dengan Goals. Jangan menambah fitur di luar lingkup tanpa fase baru.
4. Semua istilah teknis yang berulang ada di Lampiran A (Glosarium).

Struktur dokumen:

| Bagian | Isi |
|---|---|
| 1 | Ringkasan produk, prinsip, ruang lingkup |
| 2 | Arsitektur & alur data |
| 3 | Child Agent (detail komponen) |
| 4 | Parent App |
| 5 | Backend: skema, keamanan, kontrak API |
| 6 | Tumpukan teknologi & struktur proyek |
| 7 | Biaya dan kuota gratis |
| 8 | Peta jalan & kriteria selesai per fase |
| 9 | Risiko & mitigasi |
| 10 | Kepatuhan, privasi, dan etika |
| 11 | Rencana pengujian & QA |
| 12 | Observabilitas & operasi |
| Lampiran | Glosarium, ADR, matriks izin, checklist rilis, definisi selesai |

---

## 1. Ringkasan Produk

### 1.1 Visi

Membantu orang tua anak SD mengatur penggunaan HP anak dengan cara yang **jelas, adil, dan tetap menghormati anak** — bukan aplikasi mata-mata, melainkan "aturan rumah" yang bisa dilihat dan dimengerti anak.

### 1.2 Dua aplikasi, satu backend

| Aplikasi | Dipasang di | Fungsi |
|---|---|---|
| **Child Agent** ("Penjaga Anak") | HP anak | Menegakkan aturan, mencatat aktivitas, melindungi dirinya dari dihapus tanpa izin |
| **Parent App** | HP orang tua | Mengatur aturan, melihat aktivitas, menyetujui permintaan izin, menerima peringatan |
| **Backend** (Supabase + FCM) | Cloud gratis | Akun, sinkronisasi aturan, penyimpanan log, push notification |

### 1.3 Keputusan teknologi (final)

| Keputusan | Pilihan | Alasan |
|---|---|---|
| Bahasa & UI | Kotlin + Jetpack Compose (Material 3) | Fitur inti ada di API Android; satu bahasa untuk dua app |
| Tidak memakai Flutter | — | Semua fitur kritis (Accessibility, VpnService, DeviceAdmin, UsageStats) adalah API native; bridge lintas framework menambah risiko |
| Versi web & iOS | Ditunda (fase 8, opsional) | Fokus membangun produk inti dulu |
| Backend | Supabase (Postgres + Auth + Realtime + Edge Functions) | Gratis, RLS kuat, cukup untuk skala keluarga |
| Push | Firebase Cloud Messaging | Gratis, andal, data message high priority |
| `minSdk` | 26 (Android 8.0) | Akses ke API penting (VpnService stabil, UsageStats, foreground service) |
| `targetSdk` | Versi terbaru yang diwajibkan Play Store | Memenuhi kebijakan Play & keamanan platform |

### 1.4 Prinsip produk (tak boleh dilanggar)

1. **Default allowlist.** Semua terkunci; orang tua membuka yang boleh. Lebih aman dan lebih mudah dijelaskan ke anak.
2. **Enforcement lokal.** Aturan ditegakkan di HP anak, jadi tetap berjalan saat offline. Cloud hanya untuk sinkronisasi & laporan.
3. **Transparan.** Anak tahu HP-nya dijaga: ada notifikasi tetap (foreground service) dan layar persetujuan/setup oleh orang tua. Tidak ada penyembunyian aplikasi.
4. **Data minimal.** Hanya nama aplikasi, domain, dan durasi. **Tidak** menyadap isi pesan, isi layar, kunci sandi, atau tangkapan layar.
5. **Fail-safe, bukan fail-open.** Jika sistem proteksi gagal, arah kegagalan harus aman (perangkat ditandai tidak terlindungi dan orang tua diberi tahu), bukan diam-diam terbuka.
6. **Bisa dilepas.** Orang tua selalu punya jalur sah untuk mematikan/menghapus (dengan verifikasi), sesuai hak konsumen.

### 1.5 Non-Goals (di luar lingkup)

Agar proyek tidak melebar, hal-hal berikut **secara sadar tidak dikerjakan**:

- Membaca isi pesan/chat, riwayat panggilan detail, atau tangkapan layar.
- Melacak lokasi real-time secara terus-menerus (lokasi hanya opsional di fase 8).
- Rekam suara, kamera tersembunyi, keylogger.
- Monitoring media sosial tingkat konten (hanya domain/aplikasi + kategori).
- Multi-orang-tua dengan pembagian peran rumit (cukup satu owner + anggota keluarga opsional).
- Versi iOS/web pada MVP.

### 1.6 Persona

| Persona | Kebutuhan utama | Rasa sakit |
|---|---|---|
| **Orang tua (35–45)** | Cepat tahu anak buka apa, cepat mengubah aturan, yakin proteksi tidak dimatikan anak | Tidak paham teknis; takut aplikasi ribet atau bikin anak marah |
| **Anak SD (7–12)** | Bisa minta izin dengan mudah; HP tidak "rusak"/aneh | Bingung kenapa aplikasi tiba-tiba diblokir; merasa tidak dipercaya |
| **Kakak/adik (opsional)** | Satu HP dipakai bergantian dengan profil berbeda | Satu HP = satu anak (asumsi MVP) |

---

## 2. Arsitektur Keseluruhan

### 2.1 Diagram komponen

```
┌────────────────────── HP ANAK ──────────────────────┐        ┌──────────── CLOUD (GRATIS) ───────────────┐
│  UI Layer: Kid Launcher · Layar Blokir · Layar PIN  │        │  Supabase                                 │
│ ┌─────────────────────────────────────────────────┐ │        │   ├ Auth (orang tua; token perangkat anak) │
│ │ PolicyEngine (inti keputusan)                   │ │        │   ├ Postgres + RLS                         │
│ │  input: app/domain/waktu → output: ALLOW/BLOCK  │ │        │   ├ Edge Functions (pairing, kirim FCM,    │
│ └──────▲───────────▲───────────▲──────────────────┘ │        │   │   ringkasan harian)                    │
│  AppMonitor    WebFilter    ScheduleManager          │        │   └ Realtime (dashboard saat dibuka)       │
│ (UsageStats+  (VpnService   (jam sekolah/tidur,      │ HTTPS  │  Firebase Cloud Messaging (push)           │
│  Accessibility) DNS lokal)   batas waktu)            │◄──────►│  GitHub Actions (build APK, backup, cron)  │
│  TamperGuard · Heartbeat · EventQueue · SyncWorker   │  FCM   │  GitHub Releases/Pages (CDN blocklist)     │
│  Room DB: policy_snapshot · event_queue · grants     │        └──────────────────────┬──────────────────┘
│  Foreground Service · DeviceAdmin / DeviceOwner      │                               │ Realtime + FCM
└──────────────────────────────────────────────────────┘                               ▼
                                                                          ┌──────── HP ORANG TUA ────────┐
                                                                          │ Parent App (Compose)         │
                                                                          │  Dashboard · Aturan ·        │
                                                                          │  Permintaan · Laporan ·      │
                                                                          │  BiometricPrompt             │
                                                                          └──────────────────────────────┘
```

### 2.2 Alur data utama

| Alur | Langkah | Catatan keandalan |
|---|---|---|
| **Aktivitas** | AppMonitor/WebFilter → EventQueue (Room) → SyncWorker kirim batch tiap 2–5 menit → Postgres → Realtime ke dashboard | At-least-once; pakai `event_id` (UUID) untuk dedup di server |
| **Perubahan aturan** | Orang tua ubah aturan → Postgres (`policy_version++` via trigger) → Edge Function kirim FCM data message → Agent ambil aturan baru → PolicyEngine update → kirim **ack** (`policy_version_applied`) | Jika FCM gagal, agent tetap menarik aturan saat heartbeat berikutnya (polling `?since=`) |
| **Minta izin** | Anak tekan "Minta izin" → `access_requests` → FCM ke orang tua → keputusan → `time_grants` → FCM ke anak → aplikasi dibuka dengan hitung mundur | Permintaan punya TTL; jika tidak diputuskan dalam X jam → auto-expire |
| **Peringatan tamper** | Agent mendeteksi (VPN dicabut, izin dimatikan) → kirim sinyal + `protection_ok=false`. Jika tak ada heartbeat melewati ambang, cron server menandai offline & memberi tahu orang tua | Dua jalur: push langsung + deteksi dari sisi server (tidak bergantung pada agent) |

### 2.3 Model sinkronisasi aturan (penting)

- Aturan disimpan server sebagai **snapshot** per anak dengan `version` monoton naik.
- Agent menyimpan **salinan lokal penuh** aturan terakhir (`policy_snapshot` di Room) sehingga **berfungsi penuh offline**.
- Sinkronisasi bersifat **pull-based dengan notifikasi**: FCM hanya memberi tahu "ada versi baru"; agent yang menarik `/policy?since=N`. Ini menghindari payload besar lewat FCM dan membuat sistem tahan terhadap FCM yang tidak sampai.
- **Idempoten:** menerapkan aturan versi sama dua kali tidak mengubah apa pun.

---

## 3. Child Agent

### 3.1 Matriks izin & API

| Fungsi | API / Izin | Wajib? | Catatan |
|---|---|---|---|
| Aplikasi foreground | `UsageStatsManager` (`PACKAGE_USAGE_STATS`, Usage Access) | Ya | Sumber durasi & deteksi |
| Deteksi cepat + blokir | `AccessibilityService` (`TYPE_WINDOW_STATE_CHANGED`) | Ya | Perlu deklarasi Play; jelaskan use case parental control |
| Layar blokir | Activity penuh layar, cadangan `SYSTEM_ALERT_WINDOW` | Ya | Kembali ke Home setelahnya; ramah anak |
| Filter web | `VpnService` + TUN lokal | Fase 4 | Hanya baca DNS; tidak meneruskan data ke server VPN |
| Daftar aplikasi terpasang | `QUERY_ALL_PACKAGES` | Ya | Perlu justifikasi Play |
| Notifikasi | `POST_NOTIFICATIONS` (Android 13+) | Ya | Wajib untuk foreground service |
| Jalan terus | Foreground Service (`foregroundServiceType`), WorkManager, `RECEIVE_BOOT_COMPLETED`, pengecualian battery optimization | Ya | Lihat 3.5 |
| Anti-hapus | `DeviceAdminReceiver` / Device Owner | Ya | Lihat 3.4 |
| Instal aplikasi baru | `PACKAGE_ADDED` (receiver dinamis di service) | Ya | Status awal: menunggu persetujuan |
| Lokasi (opsional) | `ACCESS_FINE_LOCATION` + background | Fase 8 | Tidak masuk MVP |

> **Kebijakan izin:** setiap permintaan izin dilakukan lewat **wizard onboarding** yang dijalankan orang tua saat pairing, dengan penjelasan bahasa manusia ("Supaya bisa memblokir aplikasi, kami perlu izin Aksesibilitas"). Jangan menyembunyikan maksud izin.

### 3.2 PolicyEngine (otak keputusan)

**Prinsip:** modul Kotlin murni (tanpa dependensi Android), input → output deterministik, 100% unit-testable.

**Tipe inti (kontrak):**

```kotlin
enum class Decision { ALLOW, BLOCK, LIMITED } // LIMITED = boleh s.d. batas harian

data class PolicyInput(
    val now: Instant,
    val localZone: ZoneId,
    val targetType: TargetType,      // APP | DOMAIN
    val target: String,              // packageName atau domain
    val category: String?,
    val tamperLocked: Boolean,
    val schedule: ActiveSchedule?,   // jadwal yang sedang aktif, jika ada
    val grants: List<TimeGrant>,     // izin sementara aktif
    val rules: PolicyRules,          // snapshot aturan
    val usageTodayMs: Long,
    val dailyLimitMs: Long?
)

data class PolicyResult(
    val decision: Decision,
    val reason: ReasonCode,          // untuk audit & penjelasan ramah anak
    val matchedRule: String?         // id aturan yang menang
)
```

**Urutan evaluasi (berhenti di aturan pertama yang cocok):**

| # | Aturan | Hasil |
|---|---|---|
| 1 | Mode darurat/tamper terkunci? | sesuai kebijakan (umumnya BLOCK kecuali darurat) |
| 2 | Allowlist darurat (telepon, SMS, kontak darurat, Parent App, pengaturan sistem terbatas) | ALLOW |
| 3 | Jadwal aktif (tidur / jam belajar) | ALLOW hanya paket `allow_only`; selain itu BLOCK |
| 4 | `time_grant` aktif | ALLOW sampai kedaluwarsa |
| 5 | Aturan per-aplikasi | ALLOW / BLOCK / LIMITED |
| 6 | Aturan per-kategori | ALLOW / BLOCK / LIMITED |
| 7 | Batas waktu harian terlampaui? | BLOCK |
| 8 | Default profil usia | SD awal: BLOCK; SD akhir: sesuai kategori |

**Untuk domain (web):** urutan sama dengan tambahan setelah langkah 4 → allowlist domain → blocklist domain → kategori → default.

**Aturan kejelasan (edge cases yang harus diuji):**

- Dua jadwal tumpang tindih → jadwal dengan prioritas `lock_all` menang.
- Jadwal melewati tengah malam (mis. 21.00–06.00) → dihitung benar lintas hari.
- Grant untuk target yang juga diblokir kategori → **grant menang** (aturan #4 di atas kategori).
- Zona waktu berubah / jam diubah anak → gunakan `elapsedRealtime` + waktu server sebagai pembanding (lihat 3.4).
- Clock skew ke belakang → jadwal tetap dihitung dari waktu "tepercaya" (lihat Lampiran B ADR-006).

> **Kontrak pengujian:** setiap `ReasonCode` punya minimal satu unit test. Cakupan modul `core-policy` ≥ 90%.

### 3.3 Web Filter (VPN DNS lokal)

- `VpnService` membuat TUN; hanya rute DNS (atau semua lalu lintas diteruskan apa adanya).
- Parse paket DNS query → ambil domain → tanya PolicyEngine.
- **ALLOW** → teruskan ke upstream DNS. **BLOCK** → balas NXDOMAIN atau IP halaman "Situs dikunci".
- Struktur data: Bloom filter + trie di memori, dimuat dari file blocklist (diunduh dari CDN statis GitHub Pages, perbarui mingguan via WorkManager).
- **SafeSearch** dipaksa lewat DNS rewrite. Lapisan tambahan opsional: DNS upstream ramah keluarga.
- **Pengaman bypass:** deteksi perubahan Private DNS, `onRevoke()` pada VPN → tampilkan layar kunci + kirim peringatan.
- **Batas jujur:** filter berbasis DNS tidak menyaring konten di dalam HTTPS/bundel aplikasi; jangan menjanjikan lebih dari kemampuan. (Masuk ke komunikasi ke orang tua.)

### 3.4 Perlindungan anti-hapus: dua mode

| | **Mode Standar** | **Mode HP Khusus Anak (Device Owner)** |
|---|---|---|
| Cara aktif | Device Admin + Accessibility | Provisioning QR, atau `adb dpm set-device-owner` (uji) |
| Hapus aplikasi | Diblokir selama admin aktif; pencabutan dicegat layar PIN | `setUninstallBlocked`, `DISALLOW_UNINSTALL_APPS` |
| Blokir aplikasi | Overlay + launcher | `setPackagesSuspended` (diblokir total oleh sistem) |
| Cegah reset/safe mode | Tidak bisa | `DISALLOW_FACTORY_RESET`, `DISALLOW_SAFE_BOOT` |
| VPN tidak bisa dimatikan | Deteksi + peringatan | `setAlwaysOnVpnPackage` + lockdown |
| Instal aplikasi | Deteksi + minta persetujuan | `DISALLOW_INSTALL_APPS` |
| Cocok untuk | HP anak yang sudah dipakai (mayoritas) | HP baru atau yang direset khusus anak |

**Layar PIN orang tua di HP anak:** saat anak membuka App info atau Device admin aplikasi ini, Accessibility menampilkan layar PIN. Pencocokan lewat server (atau kode OTP sekali pakai yang muncul di Parent App), dengan **lockout** setelah beberapa kali salah (mis. 5 percobaan → jeda 15 menit, eskalasi).

**Deteksi tamper (semua memicu peringatan ke orang tua):**

| Kejadian | Sumber deteksi | Aksi |
|---|---|---|
| Accessibility/Usage Access dicabut | cek berkala `Settings.Secure`, `AppOpsManager` | Peringatan + `protection_ok=false` |
| VPN dicabut | `onRevoke()` | Layar kunci + peringatan |
| Device admin dinonaktifkan | `DeviceAdminReceiver.onDisabled` | Peringatan + coba pulihkan |
| Jam diubah | `ACTION_TIME_CHANGED` + banding `elapsedRealtime` & waktu server | Pakai waktu tepercaya + peringatan |
| Tidak ada heartbeat | cron server (lihat 5.1) | Tandai offline + peringatan |

### 3.5 Jalan 24 jam di berbagai merek HP

- Foreground service + `START_STICKY` + watchdog WorkManager periodik.
- **Onboarding per merek** (Xiaomi/MIUI, Oppo/ColorOS, Vivo/Funtouch, Samsung/One UI, Huawei/EMUI): arahkan ke Autostart dan Battery: Unrestricted. Sertakan screenshot per merek.
- Heartbeat tiap ±15 menit (batas minimum WorkManager), plus FCM high priority untuk membangunkan agen.
- **Uji baterai:** target konsumsi < 5% per 24 jam pada perangkat uji (ukur dengan Battery Historian).

### 3.6 Kid Launcher

- Aplikasi anak mendaftar sebagai HOME launcher (opsional, bisa dimatikan orang tua).
- Layar hanya menampilkan aplikasi yang diizinkan (ikon besar), plus tombol "Minta izin".
- Anak tidak melihat aplikasi terlarang → mengurangi konflik & godaan.
- Ada indikator sederhana "sedang waktu belajar/tidur" agar anak paham alasannya.

### 3.7 Struktur internal Child Agent (modul)

```
service/      → ForegroundService, WatchdogWorker, BootReceiver
monitor/      → AppMonitor (UsageStats), AccessibilityMonitor
filter/       → VpnDnsService, DnsResolver, BlocklistRepo
enforce/      → Blocker (overlay), Suspender (Device Owner), KidLauncher
policy/       → bridge ke core-policy + PolicyRepository (snapshot)
sync/         → SyncWorker, EventQueue, HeartbeatWorker, FcmService
protection/   → DeviceAdminReceiver, TamperGuard, PinGateActivity
ui/           → OnboardingWizard, BlockScreen, PermissionRequestScreen, KidHome
```

---

## 4. Parent App: Layar dan Fitur

| Layar | Isi | Catatan UX |
|---|---|---|
| Login / Daftar | Email + sandi, persetujuan privasi (catat versi & waktu) | Persetujuan wajib tercatat (lihat §10) |
| Kunci aplikasi | `BiometricPrompt` (sidik jari/Face) tiap membuka | Fallback PIN perangkat |
| Beranda | Anak, status perangkat (online, baterai, terakhir terlihat), "sedang membuka: …" | Refresh via Realtime saat dibuka |
| Aktivitas | Timeline aplikasi & website, grafik durasi per hari/minggu | Data agregat dari `usage_daily` |
| Aturan Aplikasi | Daftar aplikasi terpasang → Izinkan/Blokir/Batasi/Kategori | Cari + filter kategori |
| Aturan Web | Allow/Block domain, kategori, SafeSearch | Tambah domain cepat |
| Jadwal | Jam sekolah, belajar, tidur, hari libur | Preset "Hari Sekolah" |
| Permintaan | Daftar permintaan izin (15/30/60 menit, hari ini, tolak) | Notifikasi push + badge |
| Perangkat | Pairing baru, status proteksi, mode (Standar/Device Owner), kode OTP anti-hapus | Status perlindungan jelas: terlindungi / perlu tindakan |
| Peringatan | Tamper, aplikasi baru, upaya membuka konten terblokir | Dikelompokkan agar tidak bising |
| Pengaturan | Retensi data, hapus data anak, ekspor, kontak darurat | Tombol "Hapus semua data anak" (hak subjek data) |

**Prinsip UX orang tua:** aksi umum (blokir aplikasi, setujui izin) ≤ 2 ketukan dari Beranda.

---

## 5. Backend: Data dan Keamanan

### 5.1 Skema (Postgres)

```sql
create table families (
  id uuid primary key default gen_random_uuid(),
  owner_id uuid references auth.users,
  created_at timestamptz default now()
);

create table children (
  id uuid primary key default gen_random_uuid(),
  family_id uuid references families,
  name text,
  birth_year int,
  age_profile text check (age_profile in ('sd_awal','sd_akhir'))
);

create table devices (
  id uuid primary key default gen_random_uuid(),
  child_id uuid references children,
  fcm_token text,
  model text,
  mode text default 'standard',
  agent_version text,
  policy_version_applied int default 0,
  last_seen timestamptz,
  protection_ok boolean default true
);

create table pairing_codes (
  code text primary key,
  child_id uuid,
  expires_at timestamptz,
  used boolean default false
);

create table app_rules (
  child_id uuid, package_name text, app_label text, category text,
  status text check (status in ('allowed','blocked','pending','limited')),
  daily_limit_min int,
  primary key (child_id, package_name)
);

create table category_rules (
  child_id uuid, category text, status text, daily_limit_min int,
  primary key (child_id, category)
);

create table web_rules (
  child_id uuid, domain text,
  status text check (status in ('allow','block')),
  primary key (child_id, domain)
);

create table web_category_policy (
  child_id uuid, category text, action text,
  primary key (child_id, category)
);

create table schedules (
  id uuid primary key default gen_random_uuid(),
  child_id uuid, name text,
  days int[], start_time time, end_time time,
  mode text check (mode in ('lock_all','allow_only')),
  allowed_packages text[]
);

create table policy_meta (
  child_id uuid primary key, version int default 1,
  updated_at timestamptz default now()
);

create table access_requests (
  id uuid primary key default gen_random_uuid(),
  child_id uuid, target_type text, target text, reason text,
  status text default 'pending', grant_minutes int,
  created_at timestamptz default now(), decided_at timestamptz
);

create table time_grants (
  id uuid primary key default gen_random_uuid(),
  child_id uuid, target text, expires_at timestamptz
);

create table app_events (
  device_id uuid, ts timestamptz, package_name text,
  event text, duration_ms int
) partition by range (ts);

create table web_events (
  device_id uuid, ts timestamptz, domain text, action text
) partition by range (ts);

create table usage_daily (
  child_id uuid, day date, package_name text,
  total_ms bigint,
  primary key (child_id, day, package_name)
);

create table alerts (
  id uuid primary key default gen_random_uuid(),
  child_id uuid, type text, detail text,
  created_at timestamptz default now(), seen boolean default false
);
```

**Catatan penguatan skema (tambahan dari revisi):**

- Tambahkan `event_id uuid primary key` di `app_events` & `web_events` untuk **dedup** batch upload (`on conflict do nothing`).
- Tambahkan `devices.heartbeat_at timestamptz`, `devices.battery_pct int`, `devices.apps_reported_at timestamptz`.
- Tambahkan `device_tokens(device_id, token_hash, revoked_at)` agar token perangkat bisa dicabut.
- Tambahkan `audit_log(actor_id, family_id, action, target, at)` untuk perubahan aturan (akuntabilitas & pemulihan).
- `pairing_codes` tambahkan `attempts int default 0` untuk rate limit redeem.

**Trigger & job terjadwal (pg_cron):**

| Job | Fungsi |
|---|---|
| Triger aturan | Setiap perubahan `app_rules`, `category_rules`, `web_rules`, `web_category_policy`, `schedules` → `policy_meta.version++` |
| Agregasi harian | Ringkas event → `usage_daily` (lihat `DATABASE.md` §6: langsung saat event masuk + tiap 15 menit, bukan lagi sekali sehari) |
| Retensi | Hapus event > 7–30 hari, alert > 90 hari |
| Heartbeat | Tandai device offline jika `last_seen` > ambang (mis. 45 menit) → buat alert |
| Expiry | Tutup `access_requests` pending yang lewat TTL; hapus `time_grants` kedaluwarsa |
| Keep-alive | Ping proyek Supabase agar tidak di-pause karena tidak aktif seminggu |

### 5.2 Keamanan

- **RLS (Row Level Security):** orang tua hanya mengakses baris dengan `family.owner_id = auth.uid()`. Perangkat anak memakai **token terbatas** (klaim `device_id`) yang hanya boleh: insert event miliknya, select aturan anaknya, membuat permintaan izin.
- **Pairing:** orang tua membuat kode 6 digit/QR (berlaku ±10 menit, sekali pakai). Edge Function menukar kode dengan **token perangkat** (bukan token user).
- **PIN orang tua** disimpan sebagai hash (Argon2/bcrypt), dengan rate limit + lockout.
- **Transport & storage:** TLS di semua jalur; token di **Android Keystore**; **EncryptedSharedPreferences** di klien.
- **Tanpa SDK iklan atau pelacak pihak ketiga** di Child Agent.
- **Prinsip hak akses minimal:** token perangkat tidak bisa membaca data keluarga lain, tidak bisa mengubah aturan (hanya membaca), hanya bisa mengirim event + permintaan izin.

**Matriks akses (ringkas):**

| Aktor | Baca aturan | Tulis aturan | Kirim event | Baca log anak lain | Buat permintaan izin |
|---|---|---|---|---|---|
| Orang tua (owner) | ✔ (keluarga sendiri) | ✔ | — | ✘ | — |
| Perangkat anak | ✔ (anaknya) | ✘ | ✔ (device_id sendiri) | ✘ | ✔ |
| Edge Function | sesuai service role | — | — | — | — |

### 5.3 Kontrak pesan

**FCM ke HP anak** (data message, high priority):

```json
{"type":"policy_changed","version":42}
{"type":"grant","target":"com.game.x","expires_at":"2026-12-01T10:30:00Z"}
{"type":"lock_now"}
{"type":"otp","purpose":"disable_protection"}
```

**FCM ke HP orang tua:**

```json
{"type":"access_request","request_id":"...","child_id":"...","target":"com.game.x"}
{"type":"alert","alert_type":"vpn_revoked","child_id":"..."}
{"type":"device_offline","child_id":"...","last_seen":"..."}
```

**Endpoint inti (Edge Functions / PostgREST):**

| Metode | Endpoint | Pemakai |
|---|---|---|
| POST | `/pair/create` | Orang tua |
| POST | `/pair/redeem` | Perangkat anak |
| GET | `/policy?since=41` | Perangkat anak |
| POST | `/events/batch` | Perangkat anak |
| POST | `/heartbeat` | Perangkat anak |
| POST | `/access-requests` | Perangkat anak |
| POST | `/access-requests/{id}/decision` | Orang tua |
| GET | `/reports/daily` | Orang tua |

**Kontrak batch event (contoh):**

```json
{
  "device_id": "…",
  "policy_version": 42,
  "events": [
    {"event_id":"uuid","ts":"2026-12-01T09:00:00Z","type":"app","package":"com.game.x","duration_ms":120000},
    {"event_id":"uuid","ts":"2026-12-01T09:05:00Z","type":"web","domain":"contoh.com","action":"block"}
  ]
}
```

Respons: `200 {"accepted": n, "duplicates": m, "policy_version": 42}`. Jika `policy_version` di respons > yang dipakai agent → agent menarik aturan baru.

---

## 6. Tumpukan Teknologi & Struktur Proyek

| Lapisan | Teknologi |
|---|---|
| Bahasa & UI | Kotlin, Jetpack Compose, Material 3 |
| Arsitektur | MVVM + Clean Architecture, Hilt (DI), Coroutines/Flow |
| Lokal | Room, DataStore, WorkManager |
| Jaringan | supabase-kt atau Retrofit + OkHttp, kotlinx.serialization |
| Push | Firebase Cloud Messaging |
| Crash | Firebase Crashlytics (Child Agent tanpa pelacak pihak ketiga tambahan) |
| Backend | Supabase (Postgres, Auth, Realtime, Edge Functions) |
| CI/CD | GitHub Actions (build, lint, test, rilis APK ke GitHub Releases) |
| Uji | JUnit, MockK, Turbine, Espresso/Compose UI test, emulator + HP fisik |

**Struktur proyek (satu repo, multi-modul):**

```
/app-child       → Child Agent (service, VPN, accessibility, launcher)
/app-parent      → Parent App
/core-policy     → PolicyEngine (Kotlin murni, unit-testable)
/core-data       → model, Room, repository, API client
/core-ui         → tema dan komponen bersama
/supabase        → migrasi SQL, RLS, Edge Functions
/.github         → workflow CI, backup, cron ping
/docs            → dokumen ini, ADR, kebijakan privasi
```

---

## 7. Biaya dan Batas Gratis

| Komponen | Biaya | Catatan |
|---|---|---|
| Pengembangan | Gratis (waktu) | — |
| Supabase tier gratis | Gratis | Ada kuota DB/bandwidth/realtime; pause jika tidak aktif seminggu |
| FCM | Gratis | — |
| GitHub Actions/Releases/Pages | Gratis | Dalam kuota menit free tier |
| Distribusi APK langsung | Gratis | Cara utama untuk pilot |
| Google Play | US$25 sekali | Hanya jika memutuskan rilis ke Play |

**Hemat kuota:** batch event, simpan hanya domain + nama aplikasi, retensi 7–30 hari, blocklist dari CDN statis (GitHub Pages), ekspor backup mingguan via GitHub Actions (free tier tidak menjamin backup).

**Pengaman pause proyek:** cron ping harian (GitHub Actions) + alert jika ping gagal.

---

## 8. Peta Jalan & Kriteria Selesai

| Fase | Hasil | Estimasi (1–2 dev) | **Definition of Done (ringkas)** |
|---|---|---|---|
| 0 – Fondasi | Repo, Supabase, skema + RLS, Auth, CI | 1–2 minggu | Migrasi jalan, RLS teruji, CI hijau |
| 1 – Pairing & pantau | Pairing, foreground service, UsageStats, kirim event, dashboard dasar | 4–6 minggu | Event sampai ke server < 5 menit, dashboard menampilkan durasi |
| 2 – Kontrol aplikasi | PolicyEngine, daftar aplikasi, blokir (Accessibility + layar blokir), sinkron aturan via FCM | 4–6 minggu | Ubah aturan di parent → berlaku di HP anak < 10 detik (online); offline tetap menegakkan |
| 3 – Izin & jadwal | Minta izin, time grants, jadwal, batas waktu | 3–5 minggu | Grant & jadwal akurat lintas tengah malam |
| 4 – Filter web | VPN DNS, blocklist, kategori, SafeSearch, allow/block domain | 5–7 minggu | Domain blokir → halaman kunci; deteksi VPN dicabut |
| 5 – Proteksi | Device Admin, layar PIN, deteksi tamper, heartbeat, peringatan | 3–5 minggu | Semua jalur tamper memicu peringatan; offline terdeteksi |
| 6 – Kid Launcher & Device Owner | Launcher anak, mode HP khusus, `setPackagesSuspended` | 4–6 minggu | Mode Device Owner memblokir uninstall & reset |
| 7 – Uji & pilot | Uji merek HP, baterai, pilot 3–5 keluarga via APK, privasi, perbaikan | 3–4 minggu | Lolos checklist rilis (Lampiran D) |
| 8 – Opsional | Play Store, lokasi, laporan mingguan, web/iOS | sesuai kebutuhan | — |

**Total** sekitar **6–9 bulan** untuk satu pengembang, atau **4–6 bulan** untuk dua.
**Fase 0–3 sudah menjadi produk yang berguna** untuk keluarga sendiri — titik rilis pilot pertama.

---

## 9. Risiko dan Mitigasi

| Risiko | Dampak | Kemungkinan | Mitigasi |
|---|---|---|---|
| Kebijakan Google Play (Accessibility, VPN, QUERY_ALL_PACKAGES) | Tinggi | Sedang | Mulai dari distribusi APK; siapkan video demo + deklarasi sebelum ke Play |
| Proses dibunuh vendor | Tinggi | Tinggi | Onboarding per merek, watchdog, FCM, uji di Xiaomi/Oppo/Vivo sejak awal |
| Bypass (reset pabrik, safe mode, HP lain) | Tinggi | Sedang | Mode Device Owner, deteksi offline, komunikasi dengan anak |
| Akurasi kategori | Sedang | Sedang | Orang tua bisa koreksi manual; daftar diperbarui berkala |
| Kuota gratis habis | Sedang | Rendah–Sedang | Batching, retensi pendek, jalur pindah ke Postgres/VPS sendiri |
| Kepercayaan anak & konflik keluarga | Tinggi | Sedang | Mode transparan, bahasa ramah anak, tanpa menyadap isi pesan, libatkan anak dalam setup |
| Kesalahan blokir (false positive) | Sedang | Sedang | Tombol "Minta izin" mudah, alasan blokir jelas, allowlist darurat |
| Kehilangan akses orang tua (lupa PIN/lockout) | Tinggi | Rendah | Jalur pemulihan lewat login akun + OTP, tercatat di audit |

---

## 10. Kepatuhan, Privasi, dan Etika

### 10.1 UU PDP No. 27/2022 (Indonesia)

- **Dasar pemrosesan:** persetujuan orang tua/wali; catat versi kebijakan + waktu + identitas pemberi.
  *Tercatat di tabel `privacy_consents` (`DATABASE.md` §5.4, kontrak `API.md` §6a); teks Kebijakan Privasi v1 lengkap tersedia di aplikasi (`PrivacyPolicyScreen`) dan di `docs/kebijakan-privasi.md` / `docs/kebijakan-privasi.html` (`ROADMAP.md` celah 5; GitHub Pages belum diaktifkan di repo).*
- **Data minimal:** nama aplikasi, domain, durasi — tidak ada isi pesan/layar/suara.
- **Hak subjek data:** akses (ekspor), hapus (hapus data anak), retensi terbatas (7–30 hari event).
  *Ekspor & hapus permanen ada di layar **Data anak** (tab Lainnya) lewat Edge Function `child-data` (`API.md` §6b, `DATABASE.md` §5.5); retensi lewat `prune_events` (migrasi `0009`). Yang belum: kebijakan retensi cadangan dan penghapusan akun orang tua sendiri (`ROADMAP.md` celah 10).*
- **Transparansi:** teks Kebijakan Privasi lengkap v1 (`docs/kebijakan-privasi.md` & `PrivacyPolicyScreen`) termasuk bagian "data yang kami kumpulkan", "data yang tidak pernah kami kumpulkan", retensi, keamanan, dan kanal kontak GitHub Issues.
- **Keamanan:** TLS, RLS, token perangkat tercakup, hash PIN.

### 10.2 Etika penggunaan

- Aplikasi **bukan alat mata-mata**. Jangan sembunyikan dari anak; setup melibatkan anak.
- Beri **penjelasan ramah anak** saat blokir (mis. "Waktu belajar, coba lagi nanti atau minta izin").
- Tidak ada fitur yang membaca privasi anak (chat, foto, riwayat penelusuran detail) — hanya kategori/domain.
- Sedemikian jauh pemantauan harus proporsional; sampaikan batas kemampuan (DNS filter tidak melihat isi HTTPS).

---

## 11. Rencana Pengujian & QA

| Jenis | Cakupan | Alat |
|---|---|---|
| Unit | `core-policy` (semua ReasonCode, edge case waktu/jadwal/grant) | JUnit, MockK |
| Unit | Repository, sync, dedup | MockK, Turbine |
| Integrasi | Room + sync worker, kontrak API | Room test, MockWebServer |
| UI | Onboarding, layar blokir, dashboard | Compose UI Test |
| End-to-end | Pairing → event → aturan → grant | Emulator + HP fisik |
| Matriks perangkat | Xiaomi, Oppo, Vivo, Samsung, Huawei (min. 1 per merek) | HP fisik |
| Baterai & daya tahan 24 jam | Konsumsi < 5%/24 jam | Battery Historian |
| Kebocoran data | RLS, token perangkat | uji SQL + skrip |
| Tamper | Semua jalur di 3.4 | manual terstruktur |

---

## 12. Observabilitas & Operasi

- **Crashlytics** di kedua app (tanpa event pelacakan perilaku tambahan).
- **Health check server:** ping harian (GitHub Actions), alert jika gagal.
- **Backup:** ekspor mingguan via GitHub Actions ke artefak privat.
- **Versi:** `agent_version`, `policy_version_applied` dipantau; device dengan versi tertinggal diberi flag.
- **Metrik produk (internal):** waktu aturan berlaku, keberhasilan sync, device online ratio, false-positive report.

---

## Lampiran A — Glosarium

| Istilah | Arti |
|---|---|
| **PolicyEngine** | Modul inti penentu ALLOW/BLOCK/LIMITED |
| **Snapshot aturan** | Salinan penuh aturan anak yang disimpan lokal untuk offline |
| **Grant** | Izin sementara berbasis waktu untuk target tertentu |
| **Tamper** | Upaya mematikan/menghapus proteksi |
| **Device Owner** | Mode admin perangkat penuh (provisioning khusus) |
| **Endapan event** | Event yang belum terkirim di EventQueue |
| **Fail-safe** | Arah kegagalan yang aman (terkunci/tandai tidak terlindungi) |

## Lampiran B — Catatan Keputusan Arsitektur (ADR)

| ADR | Keputusan | Alasan |
|---|---|---|
| ADR-001 | Kotlin native, bukan Flutter | Fitur inti = API Android |
| ADR-002 | Default allowlist | Aman & mudah dijelaskan |
| ADR-003 | Sinkronisasi pull-based + FCM sebagai notifikasi | Tahan FCM gagal, payload kecil, offline-capable |
| ADR-004 | Event dedup via `event_id` | At-least-once delivery |
| ADR-005 | Filter web berbasis DNS lokal | Hemat server, tanpa relay data |
| ADR-006 | Waktu tepercaya = `elapsedRealtime` + waktu server | Cegah manipulasi jam |
| ADR-007 | Dua mode proteksi (Standar/Device Owner) | Realitas perangkat yang sudah dipakai vs baru |
| ADR-008 | Tanpa SDK iklan/pelacak di Child Agent | Privasi & kepercayaan |

## Lampiran C — Checklist Rilis APK

- [ ] Semua izin memiliki layar penjelasan
- [ ] Onboarding per merek HP lengkap (min. 5 merek populer)
- [ ] PolicyEngine unit test ≥ 90%
- [ ] Uji tamper (semua jalur) lolos
- [ ] Uji offline (aturan tetap berlaku)
- [ ] Uji baterai 24 jam < 5%
- [ ] Kebijakan privasi & persetujuan tercatat
- [ ] Ekspor & hapus data anak berfungsi
- [ ] RLS teruji (orang tua tidak bisa lihat keluarga lain)
- [ ] Kontrak API & versi terdokumentasi
- [ ] Crashlytics aktif

## Lampiran D — Definisi "Selesai" (project-level)

Sebuah fase dinyatakan selesai jika: (1) semua item DoD fase lulus, (2) kode ter-merge dengan test, (3) dokumen ini diperbarui bila ada perubahan desain, (4) tidak ada risiko terbuka level tinggi yang belum dimitigasi.

---

*Dokumen ini adalah acuan tunggal. Perubahan desain wajib diikuti pembaruan dokumen + ADR baru.*
