# ROADMAP.md — Peta Jalan Bertahap

> Rujukan: `RANCANGAN.md` §8, `PRD.md` §10. Detail estimasi & DoD lihat `RANCANGAN.md`.

---

## Ringkasan Fase

| Fase | Nama | Hasil Utama | Estimasi |
|---|---|---|---|
| 0 | Fondasi | Repo, Supabase, skema + RLS, Auth, CI | 1–2 minggu |
| 1 | Pairing & Pantau | Pairing, foreground service, UsageStats, event, dashboard dasar | 4–6 minggu |
| 2 | Kontrol Aplikasi | PolicyEngine, blokir, sinkron aturan | 4–6 minggu |
| 3 | Izin & Jadwal | Minta izin, grant, jadwal, batas waktu | 3–5 minggu |
| 4 | Filter Web | VPN DNS, blocklist, SafeSearch | 5–7 minggu |
| 5 | Proteksi | Device Admin, layar PIN, tamper, heartbeat | 3–5 minggu |
| 6 | Launcher & Device Owner | Kid Launcher, mode Device Owner | 4–6 minggu |
| 7 | Uji & Pilot | Matriks HP, baterai, pilot keluarga | 3–4 minggu |
| 8 | Opsional | Play Store, lokasi, laporan mingguan, web/iOS | sesuai kebutuhan |

**Total:** ~6–9 bulan (1 dev) atau 4–6 bulan (2 dev). **Fase 0–3 = MVP pilot.**

---

## Milestone Rilis

| Milestone | Isi | Gate |
|---|---|---|
| **M1 — MVP pilot** | FR-01..07, FR-11, FR-12 | Checklist rilis APK lulus (dasar) |
| **M2 — Beta keluarga** | + FR-08, FR-09, FR-10 | Uji tamper + baterai lulus |
| **M3 — Rilis lengkap** | + FR-13, FR-14, Device Owner | Matriks 5 merek lulus |
| **M4 — Pasca rilis** | Play Store, lokasi opsional, web/iOS | Persetujuan PO |

---

## Kriteria Selesai per Fase

### Fase 0 — Fondasi
- [ ] Struktur repo multi-modul
- [ ] Migrasi + RLS Supabase teruji
- [ ] Auth orang tua jalan
- [ ] CI (lint/test/build) hijau
- [ ] Dokumen (PRD, API, DATABASE, dll.) tersedia

### Fase 1 — Pairing & Pantau
- [x] Pairing + token perangkat *(diverifikasi di emulator: kode 6 angka →
      `POST /pair/redeem` → token perangkat tersimpan → `GET /policy` 200)*
- [x] Foreground service & reboot restore — `MonitorService` (tipe `specialUse`,
      notifikasi tetap) + `BootReceiver`. *(diverifikasi di emulator: layanan
      `isForeground=true`, `dumpsys notification` memuat teks jujur "Mencatat
      pemakaian aplikasi…"; setelah `adb reboot` logcat menunjukkan
      `Background started FGS: Allowed … code:BOOT_COMPLETED` dan layanan hidup
      kembali tanpa membuka launcher. Saat izin Akses penggunaan dicabut, teks
      notifikasi berubah menjadi "Izin Akses penggunaan belum diberikan" —
      bukan tetap mengklaim aktif.)*
- [x] UsageStats → event < 5 menit (online) — `UsageStatsCollector` membaca
      `UsageStatsManager` tiap 60 detik dan `EventUploader` mengirim antrian ke
      `POST /events/batch`. *(diverifikasi di emulator dengan server uji lokal:
      memakai Clock 30 detik → event `package_name=com.google.android.deskclock`,
      `action="session"`, `duration_ms=29677` sampai ke server dalam < 1 menit;
      `daily_usage` lokal terisi 4 baris dan antrian `sent=1`)*
- [x] Dashboard dasar menampilkan durasi — celah 9 ditutup: `events-batch` langsung
      memanggil `aggregate_usage_range` setelah event tersimpan (jadi
      `GET /reports/daily` untuk **hari berjalan** terisi dalam hitungan detik),
      dan hari dikelompokkan memakai `app_events.local_day` yang dikirim perangkat
      — bukan tanggal UTC. Cron `aggregate_usage_daily` (tiap 15 menit) +
      `repair_usage_daily` (harian, 7 hari) menjadi jaring pengaman. *(diverifikasi
      di Postgres lokal: event 02:00 WIB masuk ke tanggal lokal yang benar, baris
      klien lama jatuh ke tanggal UTC, hitung ulang idempoten; belum diuji
      end-to-end di Supabase nyata — lihat celah 1)*
- [x] Layar Beranda orang tua (kerangka + data `/reports/daily` & `/access-requests`)
- [x] Launcher anak: grid ikon asli + saringan allowlist (`PolicyEngine`)
- [x] Pemakaian harian lokal (`daily_usage`) + kartu "Sisa waktu bermain" *(kini
      diisi pemakaian nyata dari UsageStats, bukan lagi hanya ketukan ikon;
      diverifikasi di emulator: "2 menit / 1 jam" setelah Clock + Settings dipakai)*
- [x] Tombol minta tambahan waktu → `POST /access-requests`

> Yang sudah tercentang adalah **kerangka nyata dengan data asli**, bukan fitur penuh:
> allowlist awal masih `STARTER_ALLOWLIST` untuk perangkat yang belum punya aturan,
> dan layar onboarding izin sudah ada tetapi izin Aksesibilitas/Admin baru diminta
> di Fase 4–5.
>
> **Status ringkas (setelah Paket A — UsageStats, layanan, event, onboarding,
> grant kedaluwarsa —, celah 9, jadwal lintas tengah malam, batas harian dua
> tingkat, endpoint tulis jadwal, persetujuan privasi di server, dan hak subjek
> data FR-15):** Fase 0 ~90%, Fase 1 selesai (termasuk laporan harian hari
> berjalan), Fase 2 hampir selesai (sisa: QR pairing, deploy Supabase nyata).
> Fase 3 selesai: permintaan izin, reset harian, grant kedaluwarsa, jadwal lintas
> tengah malam, jadwal yang dapat dibuat/diubah/dimatikan/dihapus orang tua, dan
> batas harian (per aplikasi + total semua aplikasi).
>
> **Fase 4–5: fondasi selesai, belum tersambung** (7 branch kontributor, PR #8–#14,
> semuanya `app-child/**`). Yang sudah ada dan teruji unit test: mesin filter web
> DNS (`WebFilterEngine` + `DnsPacket` + `DomainBlocklist` + `SafeSearchRewriter`),
> blocklist berkategori + cache atomik + `BlocklistSyncWorker` mingguan,
> `TrustedTimeTracker` (ADR-006), `TamperGuard` + antrean sinyal, PIN/OTP dengan
> lockout bertingkat, banner jadwal aktif di launcher, dan panduan onboarding per
> merek HP. **Belum ada satu pun yang berjalan di HP anak** karena belum ada
> pemanggilnya; tiap kelas ditandai `TODO(fase-4/5):` beserta pemanggil yang
> dituju. Fase 6–8 belum.

### Fase 2 — Kontrol Aplikasi
- [x] PolicyEngine + unit test ≥ 90% *(22 test, cakupan 93,2%)*
- [x] Tab Aplikasi orang tua: izin/blokir per aplikasi (`PUT /policy/app-rules`)
- [x] Perangkat anak menarik `/policy` dan memakai aturannya *(diverifikasi di emulator:
      ubah aturan di server → aplikasi di HP anak berubah tanpa membuka ulang app)*
- [x] Offline tetap menegakkan snapshot terakhir *(Room `policy_snapshot`)*
- [x] **Layar masuk orang tua** — email + sandi ke Supabase Auth, syarat persetujuan
      privasi, sesi terenkripsi + refresh token *(diverifikasi di emulator: login 200 →
      token langsung dipakai `GET /access-requests`)*
- [x] **Persetujuan privasi tercatat di server** (FR-01 AC2) — migrasi `0010`
      (`privacy_consents`: `user_id`, `policy_version`, `consented_at`,
      `consented_email`, unik per akun+versi) + Edge Function `privacy-consent`
      (`POST`/`GET`). `SignInViewModel` mencatatnya tepat setelah sesi terbentuk
      dan **membatalkan sesi** bila gagal; tab Lainnya punya layar **Privasi &
      persetujuan** berisi riwayat apa adanya (versi + tanggal), akses baca
      **teks lengkap Kebijakan Privasi v1** (`PrivacyPolicyScreen`, juga dapat
      dibaca sebelum mencentang persetujuan di layar masuk), dan tombol "Setujui
      versi ini". Salinan publik tersedia di `docs/kebijakan-privasi.md` (aktif
      di GitHub setelah merge) dan `docs/kebijakan-privasi.html` (siap GitHub
      Pages, saat ini `has_pages: false`). *(diverifikasi di Postgres lokal:
      baris kembar dicegah `unique`, `audit_log` terisi, versi tidak sah ditolak
      CHECK; Edge Function lolos esbuild — belum diuji ke Supabase nyata)*
- [x] **Ekspor & hapus permanen data anak** (FR-15 AC1–AC2) — migrasi `0011`
      (perbaikan trigger `bump_policy_version`/`log_policy_change` agar
      `delete from children` tidak gagal, kolom `devices.auth_user_id`, fungsi
      `delete_child_data()` satu transaksi) + Edge Function `child-data`
      (`GET` ekspor JSON, `DELETE` hapus). Tab Lainnya punya layar **Data anak**
      dengan tombol ekspor (berkas disimpan lewat pemilih berkas sistem/SAF) dan
      hapus permanen dengan dialog konfirmasi. *(diverifikasi di Postgres lokal:
      anak + aturan + jadwal + event + pemakaian + alert terhapus semua,
      `audit_log` berisi satu baris penghapusan, panggilan kedua → `null`;
      13 test repository + 13 test ViewModel; Edge Function lolos esbuild — belum
      diuji ke Supabase nyata)*
- [x] **UI pairing dua sisi** — kode 6 digit dibuat di tab *Lainnya* app orang tua,
      dimasukkan di app anak → `pair-redeem` → token perangkat tersimpan
      *(diverifikasi di emulator: kode → token → `GET /policy` 200)*
- [x] Profil anak: `GET/POST /children` + formulir "buat profil" saat belum ada anak
- [x] Kartu status Beranda memakai bukti nyata (`device_count`), bukan sekadar
      "profil anak ada" — profil tanpa HP terhubung tampil "HP anak belum terhubung"
- [x] Tombol **Keluar** dengan dialog konfirmasi (kembali ke layar masuk)
- [x] **Izin dari orang tua langsung terlihat di HP anak** — layar blokir
      dievaluasi ulang tiap aturan dimuat, jadi begitu orang tua menyetujui, layar
      blokir hilang dan aplikasinya terbuka tanpa anak menekan apa pun
      *(diverifikasi di emulator: `POST …/decision` → layar blokir hilang → YouTube
      terbuka)*
- [x] **Aturan aplikasi berlaku < 10 detik (online)** — launcher menarik `/policy`
      tiap 5 detik selama layar tampil (`LauncherViewModel.startPolling()`), dan
      berhenti saat layar tidak terlihat. Polling dipilih karena push FCM butuh
      proyek Firebase + kunci server yang belum ada; pola ini juga yang dipakai
      RANCANGAN §3.3 (pull-based, FCM hanya pemberitahu) *(diverifikasi di
      emulator: `PUT /policy/app-rules` → ikon YouTube hilang dalam **6,2 detik**
      tanpa menyentuh HP anak)*
- [x] **Layar blokir ramah anak** — sebab disebut apa adanya (batas waktu, jadwal,
      atau diblokir orang tua), tombol "Minta izin" memberi kabar, dan Back kembali
      ke Home (FR-06 AC3). Aplikasi `LIMITED` yang waktunya habis tetap tampil
      supaya anak bisa meminta tambahan waktu *(diverifikasi di emulator: menekan
      ikon YouTube yang batasnya habis → layar blokir; "Minta izin" →
      `POST /access-requests` 201 → "Permintaan terkirim")*
- [x] **Heartbeat perangkat** — HP anak melapor tiap 15 menit lewat
      `HeartbeatWorker` (dan tiap 10 menit selama launcher terbuka), sehingga
      `last_seen` di server tidak lagi membeku di waktu pairing dan cron
      `flag_offline_devices` tidak menandai perangkat hidup sebagai offline.
      `battery_pct` dikirim `null` bila tidak terbaca, dan `protection_ok` hanya
      `true` bila aturan orang tua benar-benar sudah diterapkan. Beranda orang tua
      menampilkannya sebagai **"Terakhir melapor"** (bukan "terakhir terlihat",
      karena tidak ada pemantauan layar — `ADR-008`)
- [x] **Token perangkat diperbarui otomatis** — `pair-redeem` memberi access token
      Supabase ±1 jam; tanpa penyegaran, aturan orang tua berhenti sampai ke HP anak
      tanpa galat. Sesi perangkat kini menyimpan `refresh_token` + kedaluwarsa,
      diperbarui 60 detik lebih awal, dan `401`/refresh ditolak → minta pairing ulang
      (bukan memakai aturan yang membeku). *(diverifikasi di emulator: header
      `/policy` memakai token hasil refresh; refresh ditolak → launcher menolak
      memakai aturan tersimpan)*

> **Celah yang masih terbuka:**
> 1. Endpoint backend lengkap tetapi **belum di-deploy/diuji** ke Supabase nyata;
>    verifikasi memakai server tiruan + pemeriksaan sintaks Edge Function.
> 2. Perubahan aturan kini berlaku < 10 detik lewat **polling** selagi launcher
>    tampil. Saat layar tidak aktif (anak sedang di dalam aplikasi lain) belum ada
>    yang menarik aturan; itu menunggu `AccessibilityService` + FCM (Fase 4).
> 3. **Layar blokir baru muncul saat anak menekan ikon di launcher.** Aplikasi yang
>    dibuka dari luar launcher (mis. dari notifikasi atau Recents) belum dicegat —
>    itu tugas `AccessibilityService` (Fase 4).
> 4. **QR pairing belum dibuat** — `qr_payload` sudah disimpan server, tetapi belum
>    ada pustaka pembuat QR di aplikasi. Kode 6 angka sudah cukup untuk pairing.
> 5. **Persetujuan privasi kini tercatat di server** (FR-01 AC2). Migrasi
>    `0010` menambah tabel `privacy_consents` (satu baris per akun + versi
>    kebijakan, `consented_at` dari jam server, `consented_email` dari sesi),
>    Edge Function `privacy-consent` (`POST`/`GET /privacy-consent`), dan
>    `SignInViewModel` mencatat persetujuan tepat setelah sesi terbentuk — bila
>    pencatatan gagal, sesi dibatalkan lagi supaya aplikasi tidak dipakai atas
>    dasar persetujuan yang tidak pernah tersimpan. Tab Lainnya kini punya
>    layar **Privasi & persetujuan** yang menampilkan riwayat apa adanya (versi +
>    tanggal), akses baca teks lengkap Kebijakan Privasi v1 (juga dapat dibuka
>    sebelum mencentang persetujuan di layar masuk), dan tombol "Setujui versi
>    ini" bila versi aplikasi belum tercatat. Salinan publik tersedia di
>    `docs/kebijakan-privasi.md` (langsung terbaca di GitHub setelah merge) dan
>    `docs/kebijakan-privasi.html` (siap untuk GitHub Pages; saat ini Pages pada
>    pengaturan repo belum diaktifkan, `has_pages: false`). Pengendali data dan
>    kanal kontak permintaan hak subjek data ditetapkan ke Pengelola Proyek
>    Penjaga Anak via GitHub Issues (dengan peringatan larangan menulis data
>    sensitif di issue publik).
> 6. **Heartbeat kini memeriksa izin, tetapi belum semua jalur tamper.** `protection_ok`
>    = aturan orang tua sudah diterapkan **dan** izin Akses penggunaan +
>    notifikasi masih ada (diperiksa di perangkat lewat `AppOpsManager` /
>    `NotificationManager`, dikirim jujur — "tidak bisa ditanya" = `false`).
>    Beranda memakai klaim itu: `protection_ok=false` dari perangkat yang masih
>    melapor membuat kartu berhenti menyebut "terlindungi" dan menampilkan
>    "Izin di HP anak perlu diperiksa". Yang belum: deteksi VPN dicabut (Fase 4),
>    Device Admin dicabut (Fase 5), `AccessibilityService` belum ada, dan belum
>    ada alert/push ke HP orang tua saat tamper terdeteksi (butuh FCM).
> 7. **Perangkat yang berhenti melapor hanya memakai ambang waktu**, bukan
>    notifikasi. Kartu Beranda berubah menjadi "HP anak belum melapor lagi"
>    setelah 45 menit tanpa laporan, tetapi belum ada alert/push ke HP orang tua
>    (FR-12 AC2) — itu butuh FCM yang belum ada.
> 8. **Gerbang konfirmasi belum terkunci mesin.** Repo kini **publik**, sehingga
>    branch protection sudah tersedia di paket gratis GitHub — tetapi belum
>    dipasang (diverifikasi: `GET /branches/main/protection` → 404 "Branch not
>    protected"). Yang berjalan sekarang: `pr-only.yml` (pelanggaran jadi merah),
>    `CODEOWNERS`, dan aturan di `KOLABORASI.md`. Kontributor dengan hak `write`
>    secara teknis masih bisa push ke `main` — dilarang aturan, bukan mesin.
>    *Catatan: beberapa dokumen lain masih menyebut "repo private"; itu keadaan
>    saat ditulis.*
> 9. **Retensi event mentah kini berjalan** (sisa terakhir celah 9).
>    `prune_events` (migrasi `0009`, harian 03:30 WIB) menghapus `app_events` +
>    `web_events` yang lebih tua dari masa retensi, dan `purge_old_alerts`
>    (03:45 WIB) menghapus `alerts` > 90 hari — keduanya sudah dijanjikan
>    `DATABASE.md` §6 tetapi sebelumnya belum ada, sehingga data pemakaian anak
>    tersimpan selamanya (melanggar NFR-02). Masa retensi 7–30 hari lewat
>    `app.event_retention_days` (bawaan 30); nilai di luar rentang atau rusak
>    dijepit ke bawaan, bukan menggagalkan job. `aggregate_usage_range` kini
>    memakai `greatest(...)` supaya hitung ulang setelah pemangkasan **tidak
>    menurunkan** angka `usage_daily` yang dulu benar. Diverifikasi di Postgres
>    lokal: event Oktober terhapus, event Desember utuh, angka lama bertahan.
>    Perangkat klien lama yang belum mengirim `local_day` masih dikelompokkan
>    memakai tanggal UTC.
> 10. **Hak subjek data (FR-15) sudah berjalan, tetapi belum semua janji
>     `SECURITY-PRIVACY.md` §5 tertutup.** Ekspor JSON dan hapus permanen data
>     anak kini ada di layar **Data anak** (tab Lainnya) lewat Edge Function
>     `child-data`. Yang belum:
>     - **Belum diuji ke Supabase nyata** — verifikasi baru di Postgres lokal +
>       esbuild (sama seperti celah 1). Penghapusan akun auth perangkat lewat
>       Admin API belum pernah dijalankan sungguhan.
>     - **Ekspor memotong event mentah di 2000 baris per jenis** (`events_truncated`
>       + `events_total` ikut ditulis di berkas). Cukup untuk berkas yang bisa
>       dibuka HP, tetapi bukan salinan penuh bila anak sangat aktif.
>     - **Penghapusan belum mencakup akun orang tua** (menghapus akun Supabase
>       Auth orang tua sendiri belum ada jalurnya).
>     - **Cadangan (backup) belum ikut terhapus** — baris yang sudah dihapus
>       masih ada di dump mingguan (`DATABASE.md` §9) sampai masa simpan backup
>       habis; kebijakan retensi backup belum ditulis.
> 11. **Fondasi Fase 4–5 sudah ada tetapi belum tersambung ke apa pun**
>     (PR #8–#14). Teruji unit test, tetapi **tidak berjalan di HP anak**:
>     - `WebFilterEngine` / `BlocklistRepository` belum dipanggil `VpnDnsService`
>       (belum ada), dan izin `BIND_VPN_SERVICE` belum dideklarasikan.
>     - `TamperGuard.evaluate()` belum dipanggil `MonitorService`; sinyal antrean
>       belum dikirim ke server dan belum ada FCM.
>     - `PinGateScreen` belum dibuka dari menu mana pun; `setPin()` belum
>       dipanggil alur pendaftaran orang tua.
>     - `TrustedTimeTracker.recordServerTime()` belum menerima waktu server, jadi
>       status waktu masih `UNSYNCED` di perangkat nyata dan `@TrustedClock` belum
>       dipakai layar mana pun.
>     - `DefaultBlocklistSyncConfig` mengembalikan `null` (URL CDN resmi belum
>       ditetapkan), sehingga `BlocklistSyncWorker` belum pernah mengunduh.
>     Semua titik masuk ini ditandai `TODO(fase-4/5):` beserta pemanggil yang
>     dituju, sesuai `AGENTS.md` §3.2.

### Fase 3 — Izin & Jadwal
- [x] Permintaan izin end-to-end *(dipindah ke Fase 2 — sudah jalan)*
- [x] Panduan autostart & hemat baterai per merek HP (FR-03) —
      `VendorBatteryGuide` + `AndroidVendorGuideOpener`: deteksi merek
      (Xiaomi/Redmi/POCO, OPPO/realme/OnePlus, vivo/iQOO, Samsung,
      Huawei/HONOR + fallback Android standar), membuka layar pengaturan OEM di
      dalam `runCatching` dengan fallback ke pengaturan baterai sistem, dan
      kartu panduan interaktif di `OnboardingScreen`. Tidak ada centang palsu
      untuk status "Mulai Otomatis" karena Android tidak menyediakan API publik
      untuk memeriksanya (Larangan L8).
- [x] Banner jadwal aktif di Kid Launcher (RANCANGAN §3.6) —
      `ActiveScheduleResolver` + `LauncherScreen`/`LauncherViewModel`: nama
      jadwal, rentang waktu, mode (`Semua dijeda`/`Sebagian aplikasi`), pesan
      ramah anak, dan penjadwalan penyaringan ulang tepat saat batas berikutnya.
      Pemilih jadwal memakai `firstOrNull { it.isActiveAt(...) }` agar tidak
      pernah berbeda pendapat dengan `PolicyEngine`. Jadwal sepanjang hari
      (`startTime == endTime`) berbatas awal hari, bukan jam mulainya.
- [x] Grant kedaluwarsa otomatis — `LauncherViewModel` memakai satu sumber waktu
      (`UsageClock`) untuk semua evaluasi dan menjadwalkan penyaringan ulang tepat
      saat grant terdekat habis, tanpa menunggu `/policy` berikutnya; penegakan
      tetap terjadi saat ikon ditekan sehingga daftar ikon basi pun tidak membuka
      aplikasi. *(5 unit test dengan waktu virtual)*
- [x] Jadwal lintas tengah malam benar — `Schedule.isActiveAt` memecah rentang
      lintas tengah malam menjadi dua bagian (malam hari mulainya + pagi
      setelahnya) dan punya cabang sendiri untuk `startTime == endTime`.
      Sebelumnya jadwal Selasa 21:00–06:00 mengunci HP setiap malam sepanjang
      minggu. *(12 unit test dengan zona disuntik)*
- [x] Reset hitungan harian pada tengah malam (zona waktu perangkat) — FR-09 AC2
- [x] Batas harian yang **dapat diatur orang tua** — dua tingkat:
      - **per aplikasi** lewat `PUT /policy/app-rules` (`daily_limit_min` hanya
        untuk `status = "limited"`, 1..1440) + dialog batas di tab Aplikasi;
      - **total semua aplikasi** lewat `PUT /policy/daily-limit` + tabel
        `daily_limits` (migrasi `0007`) + kartu di tab Jadwal.
      `PolicyEngine` memeriksa batas total sebelum aturan per-aplikasi sehingga
      aplikasi `allowed` ikut terkunci (`TOTAL_DAILY_LIMIT_REACHED`), dan launcher
      tidak lagi memakai batas bawaan 1 jam — `dailyLimitMs = null` berarti "orang
      tua belum menetapkan" (Larangan L8).
- [x] Endpoint **tulis** jadwal (`schedules`) — Edge Function `schedules`
      (`POST /schedules?child_id=`, `PUT /schedules/{id}`, `DELETE
      /schedules/{id}`) + kolom `schedules.enabled` (migrasi `0008`) sebagai
      sakelar aktif/nonaktif. Tab Jadwal kini bisa membuat, menyunting,
      mematikan, dan menghapus jadwal jam belajar/tidur; pemilih aplikasi hanya
      memuat app berstatus `allowed` karena jadwal diperiksa sebelum aturan
      per-aplikasi. *(35 unit test baru; Edge Function diverifikasi sintaks lewat
      esbuild, belum diuji terhadap Supabase nyata)*

### Fase 4 — Filter Web
- [ ] VPN DNS lokal + blocklist — **fondasi selesai, belum tersambung.**
      Sudah ada (teruji unit test): `WebFilterEngine`, `DnsPacket`,
      `DomainBlocklist`, `SafeSearchRewriter`, `DomainName`,
      `BlocklistRepository` + cache atomik SHA-256 + `BlocklistSyncWorker`
      mingguan. **Sisa:** `VpnDnsService` (butuh izin `BIND_VPN_SERVICE` di
      `AndroidManifest.xml` — wilayah Pemilik), panggil `loadInitial()` +
      `BlocklistSyncWorker.schedule()` saat app start, dan tetapkan URL CDN
      blocklist resmi (`DefaultBlocklistSyncConfig` masih `null`).
- [ ] SafeSearch — **logika selesai** (`SafeSearchRewriter`: Google, Bing,
      DuckDuckGo, YouTube + apex `youtube.com`/`youtube-nocookie.com`);
      **sisa:** dipanggil dari `VpnDnsService` saat keputusan `RewriteSafeSearch`.
- [ ] Allow/block domain — **logika selesai** di `WebFilterEngine` (urutan
      evaluasi deterministik: darurat → tamper lock → jadwal LOCK_ALL →
      webAllow/webBlock paling spesifik → `TimeGrant` → blocklist → default
      mode); **sisa:** disambungkan ke `VpnDnsService`.
- [ ] Deteksi VPN revoke — **logika selesai** (`AndroidProtectionSignalProbes.vpnActive()`
      fail-closed + `TamperGuard` menandai `VPN_REVOKED` dan `tamperLocked`);
      **sisa:** `TamperGuard.evaluate()` dipanggil `MonitorService` berkala dan
      sinyalnya dikirim ke server. `TamperPolicyConfig.requireVpn` masih `false`
      sampai VPN benar-benar aktif (agar tidak ada peringatan palsu).

### Fase 5 — Proteksi
- [ ] Device Admin + layar PIN + lockout — **logika + layar selesai, belum
      tersambung.** Sudah ada: `Pbkdf2PinHasher`, `EncryptedPinStore`
      (AES-256-GCM AndroidKeyStore), `DefaultPinGateManager` (lockout 15/30/60
      menit tahan manipulasi jam, eskalasi, OTP sekali pakai), `PinGateScreen` +
      `PinGateViewModel`. **Sisa:** buka `PinGateScreen` dari pengaturan launcher,
      panggil `setPin()` di alur pendaftaran orang tua, dan permintaan Device
      Admin (butuh `device_admin.xml` + deklarasi di `AndroidManifest.xml` —
      wilayah Pemilik).
- [ ] Semua jalur tamper memicu alert — **deteksi lokal selesai, pengiriman
      belum.** Sudah ada: `TamperGuard` + `FileTamperSignalQueue` (atomik,
      deduplikasi cooldown, kapasitas berprioritas) + `TrustedTimeTracker` +
      `ReasonCode.TAMPER_LOCKED`. **Sisa:** `MonitorService` memanggil
      `TamperGuard.evaluate()` berkala, `pendingSignals()` dikirim ke
      `POST /alerts` (sisi server — wilayah Pemilik), dan FCM push ke HP orang
      tua.
- [ ] Kunci fail-safe lintas evaluasi — **belum diputuskan.** Saat ini
      `requiresFailSafeLock` hanya terisi pada evaluasi yang *mendeteksi*
      penyimpangan; begitu anak mengembalikan jam ke angka benar, pembacaan
      kembali `TRUSTED` dengan `requiresFailSafeLock=false` padahal insiden
      belum dikonfirmasi. Uji kontributor
      (`insiden manipulasi jam tetap terkunci walau anak mengembalikan jam ke
      normal`) justru mengharapkan perilaku itu, jadi membaliknya butuh
      keputusan Pemilik + perubahan uji + catatan di `ADR/006`. Risiko saat ini
      nol karena belum ada konsumen yang membaca flag tersebut.
- [x] Heartbeat perangkat *(dipindah ke Fase 2 — sudah jalan)*
- [x] Pemeriksaan izin yang mengisi `protection_ok=false` — `DeviceStatusSource`
      memeriksa Akses penggunaan (`AppOpsManager`) dan notifikasi; heartbeat
      mengirim `protection_ok` jujur, `GET /children` meneruskannya
      (`true` hanya bila semua perangkat melapor `true`), dan Beranda berhenti
      menyebut "terlindungi" saat perangkat melaporkan izinnya dicabut. Sisa:
      deteksi VPN/Device Admin dicabut + alert/push (Fase 4–5)

### Fase 6 — Launcher & Device Owner
- [ ] Kid Launcher
- [ ] Device Owner: blokir uninstall/reset/safe mode
- [ ] `setPackagesSuspended`

### Fase 7 — Uji & Pilot
- [ ] Matriks 5 merek
- [ ] Baterai < 5%/24 jam
- [ ] Pilot 3–5 keluarga
- [ ] Privasi & persetujuan lengkap

---

## Backlog (di luar fase, ide belum diputuskan)
- Laporan mingguan sebagai email/PDF.
- Mode "keluarga besar" (kakek/nenek sebagai pengawas kedua).
- Rekomendasi aturan berbasis usia.
- Web dashboard orang tua.

> Ide backlog **tidak** dikerjakan sampai masuk fase dan mendapat persetujuan PO.
