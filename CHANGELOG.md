# CHANGELOG

Format mengikuti [Keep a Changelog](https://keepachangelog.com/id/1.1.0/) dan [SemVer](https://semver.org/lang/id/).

## [Unreleased]

### Added
- **Fondasi Fase 4–5 dari kontributor (7 branch, PR #8–#14)** — semuanya
  **fondasi, belum tersambung ke UI/layanan**, jadi belum ada perlindungan baru
  yang aktif di HP anak (Larangan L8: tidak ada teks UI yang mengklaim
  sebaliknya). Tiap kelas yang belum dipanggil ditandai `TODO(fase-4/5):`
  beserta pemanggil yang dituju (`AGENTS.md` §3.2).
  - **Filter web DNS lokal** (`feat/filter-web-dns-engine`, `app-child/.../filter/`):
    `DnsPacket` (parse query + bangun respons NXDOMAIN/alamat), `DomainName`
    (normalisasi), `DomainBlocklist` (trie berkategori), `SafeSearchRewriter`,
    dan `WebFilterEngine` yang menyatukan `PolicyEngine` + blocklist + grant
    dengan urutan evaluasi deterministik. Pemanggil yang dituju: `VpnDnsService`.
  - **Blocklist + sinkronisasi mingguan** (`feat/web-blocklist-repository-sync`):
    aset `default-blocklist.txt` berkategori, `CategorizedBlocklistParser`,
    `FileBlocklistCacheStore` atomik dengan verifikasi SHA-256 waktu-konstan,
    `HttpBlocklistRemoteFetcher` (HTTPS, tanpa redirect otomatis sehingga tidak
    bisa di-downgrade ke HTTP), `DefaultBlocklistRepository` fail-safe
    (unduhan gagal/kosong/tidak cocok tidak pernah mengganti blocklist aktif),
    dan `BlocklistSyncWorker` mingguan. `DefaultBlocklistSyncConfig` masih
    mengembalikan `null` karena URL CDN resmi belum ditetapkan — sinkronisasi
    belum pernah mengunduh apa pun.
  - **Waktu tepercaya** (`feat/trusted-time-clock-tamper`,
    `ADR/006-trusted-time.md`): `TrustedTimeTracker` berbasis `elapsedRealtime`
    + jangkar waktu server, deteksi `CLOCK_MOVED_FORWARD`/`BACKWARD` dan
    `WALL_CLOCK_REWIND_AFTER_REBOOT`/`EXTREME_FORWARD_JUMP`, high-water
    monotonik, insiden persisten, serta `@TrustedClock` sebagai adaptor
    `UsageClock`. `recordServerTime()` belum dipanggil dari mana pun sehingga
    status waktu masih `UNSYNCED` di perangkat nyata.
  - **Deteksi tamper lokal** (`feat/protection-tamper-guard`):
    `AndroidProtectionSignalProbes` fail-closed (Akses penggunaan, notifikasi,
    VPN, Device Admin/Owner, Aksesibilitas — semuanya hanya **diperiksa**, tidak
    meminta izin baru), `FileTamperSignalQueue` atomik dengan deduplikasi
    cooldown dan kapasitas berprioritas (membuang WARNING tertua lebih dulu),
    `DefaultTamperGuard` yang menandai `protectionOk=false`, `tamperLocked`
    untuk VPN/Device Admin dicabut atau jam dimanipulasi, dan
    `ReasonCode.TAMPER_LOCKED` di `PolicyEngine`. `TamperPolicyConfig` bawaan
    memakai `requireVpn/requireDeviceAdmin/requireAccessibility = false` supaya
    tidak mengirim peringatan palsu untuk fitur yang belum aktif.
  - **PIN anti-hapus** (`feat/protection-pin-gate`): `Pbkdf2PinHasher`
    (`PBKDF2WithHmacSHA256`, salt acak 16 byte, `MessageDigest.isEqual`),
    `EncryptedPinStore` (AES-256-GCM via AndroidKeyStore), `DefaultPinGateManager`
    dengan lockout persisten bertingkat 15 → 30 → 60 menit yang tahan manipulasi
    jam (memakai `maxOf` sisa waktu dinding dan monotonik), eskalasi level 3,
    OTP sekali pakai, serta `PinGateScreen`/`PinGateViewModel`. Layar ini belum
    dibuka dari menu mana pun.
  - **Banner jadwal aktif di Kid Launcher** (`feat/launcher-active-schedule-banner`,
    `RANCANGAN.md` §3.6): `ActiveScheduleResolver` menampilkan nama jadwal,
    rentang waktu, mode (`Semua dijeda`/`Sebagian aplikasi`), dan pesan ramah
    anak; `LauncherViewModel` menjadwalkan penyaringan ulang tepat saat batas
    jadwal berikutnya. Pemilih jadwal memakai `firstOrNull { it.isActiveAt(...) }`
    agar tidak pernah berbeda pendapat dengan `PolicyEngine`.
  - **Panduan onboarding per merek HP** (`feat/onboarding-vendor-battery-guide`,
    `PRD` FR-03): deteksi merek (Xiaomi/Redmi/POCO, OPPO/realme/OnePlus,
    vivo/iQOO, Samsung, Huawei/HONOR + fallback Android standar),
    `AndroidVendorGuideOpener` yang membuka layar pengaturan OEM di dalam
    `runCatching` dengan fallback ke pengaturan baterai sistem (tidak crash di
    merek tak dikenal), dan kartu panduan interaktif di `OnboardingScreen`.
    Tidak ada centang palsu untuk status "Mulai Otomatis" karena Android tidak
    menyediakan API publik untuk memeriksanya.
- **Teks Kebijakan Privasi v1 lengkap di aplikasi & dokumen publik (celah 5, UU PDP)** —
  sebelumnya centang "Saya setuju Kebijakan Privasi & UU PDP" di layar masuk
  dan layar **Privasi & persetujuan** merujuk dokumen kebijakan yang tidak bisa
  dibaca orang tua. Sekarang:
  - `PrivacyPolicyDocument` (`core-data/.../consent/PrivacyPolicyDocument.kt`)
    sebagai satu sumber kebenaran teks Kebijakan Privasi v1 (berlaku
    `29 Desember 2026`, `version` terikat ke `PrivacyPolicy.VERSION = "1"`).
    Isi disusun jujur terhadap kode & skema aktual: 10 bagian mencakup prinsip
    transparansi, pengendali data (**Pengelola Proyek Penjaga Anak**) & kanal
    kontak GitHub Issues (`https://github.com/aamsetiana/PendeteksiAktivitasAnak/issues`)
    dengan peringatan larangan menulis data sensitif di issue publik, dasar
    pemrosesan UU PDP No. 27/2022, data yang dikumpulkan vs yang tidak pernah
    diambil, izin Android yang benar-benar dipakai (`app-child/src/main/AndroidManifest.xml`),
    retensi (`7–30` hari event mentah, `90` hari alert, `30` hari lokal HP anak
    & backup mingguan GitHub Actions), keamanan/Supabase, hak ekspor (batas
    `2.000` baris, tanpa `fcm_token`) & hapus permanen data anak, serta
    keterbatasan fitur yang belum aktif (VPN DNS, Aksesibilitas, Device Admin,
    FCM, Crashlytics, hapus akun orang tua mandiri).
  - Salinan publik `docs/kebijakan-privasi.md` (langsung terbaca di GitHub
    setelah merge) serta `docs/kebijakan-privasi.html` & `docs/kebijakan-privasi.css`
    (halaman statis Long Document bertoken `DESIGN.md` mode cerah/gelap, tanpa
    font CDN, analitik, maupun skrip pihak ketiga, siap untuk GitHub Pages yang
    saat ini belum diaktifkan pada repo: `has_pages: false`).
  - `PrivacyPolicyScreen` (`app-parent/.../privasi/PrivacyPolicyScreen.kt`):
    pembaca Kebijakan Privasi lengkap dengan tombol kembali, `BackHandler`,
    tautan salinan publik & GitHub Issues (dibungkus `runCatching`), dan tombol
    opsional "Saya memahami & setuju" saat dibuka dari layar masuk.
  - `SignInScreen`: tombol `Baca Kebijakan Privasi (versi 1)` terpisah dari
    baris checkbox; `LaunchedEffect(Unit) { viewModel.reset() }` tetap di luar
    cabang `showPolicy` agar membuka lalu menutup teks kebijakan tidak menghapus
    isian email, sandi, atau centang pengguna.
  - `PrivacyScreen`: kartu `Kebijakan Privasi (versi 1)` di luar cabang status
    jaringan sehingga tetap terbaca secara offline. `MoreScreen`: subtitle baris
    **Privasi & persetujuan** diperbarui.
  - 6 unit test baru (`PrivacyPolicyDocumentTest`): versi selaras dengan
    `PrivacyPolicy.VERSION` & `CURRENT_POLICY_VERSION` Edge Function, bagian unik
    bebas placeholder, poin wajib UU PDP + kejujuran, serta sinkronisasi judul
    bagian/versi/tanggal/URL terhadap `docs/kebijakan-privasi.md` dan
    `docs/kebijakan-privasi.html`. Uji mutasi: mengubah satu judul di
    `docs/kebijakan-privasi.md` membuat 1 dari 6 test gagal; setelah dikembalikan
    seluruh 6 test lulus.
  - Detektor web: `impeccable detect --json docs/kebijakan-privasi.html` dan
    `docs/kebijakan-privasi.css` keluar `0` dengan `[]` (setelah menambahkan
    padding pada `.table-wrap`); `sloplint.mjs docs/kebijakan-privasi.html`
    keluar `0` (`0 FAIL, 0 WARN, 2 NOTE` gate 58 karena dokumen legal
    `copy: verbatim`; render tier tidak berjalan karena `puppeteer-core` tidak
    terpasang).
  - Dokumen diperbarui: `ROADMAP.md` (celah 5 & 10), `SECURITY-PRIVACY.md`
    §2/§5, `RANCANGAN.md` §10.1, `STRUKTUR.md`, `README.md`, `KOLABORASI.md` B5.
- **Ekspor & hapus permanen data anak (FR-15 AC1–AC2, UU PDP No. 27/2022)** —
  `PRD.md` FR-15, `RANCANGAN.md` §10.1, dan `SECURITY-PRIVACY.md` §5 menjanjikan
  hak subjek data: orang tua bisa meminta salinan data anaknya dan menghapusnya
  permanen. Tidak ada satu pun jalurnya — dan ternyata **tombol hapus tidak bisa
  dibuat** tanpa perbaikan di bawah: `delete from children` gagal dengan
  `insert or update on table "policy_meta" violates foreign key constraint
  "policy_meta_child_id_fkey"` karena trigger `bump_policy_version` (0003)
  menulis `policy_meta` untuk anak yang sedang dihapus. Sekarang:
  - Migrasi `0011`: `bump_policy_version` dan `log_policy_change` melewati baris
    yang anaknya sudah tidak ada. Diperbaiki **di fungsi trigger**, bukan dengan
    mematikan trigger: yang salah hanya perilakunya saat cascade — mematikan
    trigger membuat perubahan aturan lain kehilangan jejak audit. Audit juga
    dilewati saat cascade karena `to_jsonb(old)` memuat nama paket, nama jadwal,
    dan `child_id` — data anak tidak boleh tertinggal setelah penghapusan.
  - Migrasi `0011`: kolom `devices.auth_user_id` (diisi `pair-redeem` dari
    `auth.admin.createUser`). Tanpa ini akun auth perangkat yatim: token
    perangkat yang sudah bocor bisa di-refresh selamanya dan `app_metadata` masih
    menyebut `child_id` yang sudah dihapus.
  - Migrasi `0011`: fungsi `delete_child_data(p_child, p_actor)` — **satu
    transaksi** untuk semua tabel anak (bukan sederet `DELETE` yang bisa terputus
    di tengah). `p_actor` dikirim eksplisit karena Edge Function memakai service
    role tanpa JWT pengguna; karena itu EXECUTE dicabut dari
    `public`/`anon`/`authenticated`, hanya `service_role`. Mengembalikan `null`
    bila anak tidak ada → pemanggil menjawab `404`, bukan `200` karangan. Satu
    baris `audit_log` **dibuat** untuk penghapusan itu sendiri (aktor, waktu,
    jumlah baris, `child_id` saja) sebagai bukti; baris audit lama milik anak
    (yang memuat salinan aturan) dihapus.
  - Edge Function `child-data`: `GET /child-data?child_id=` (ekspor JSON) dan
    `DELETE /child-data?child_id=` (hapus). Satu function karena keduanya hak
    subjek data yang sama dan berbagi pemeriksaan kepemilikan. Sesi perangkat
    ditolak `401` — HP anak tidak boleh mengekspor/menghapus datanya sendiri.
    Ekspor **tidak** menyertakan `devices.fcm_token` (kredensial push, bukan data
    anak); event mentah dibatasi 2000 baris per jenis dan pemotongannya
    dinyatakan (`events_truncated`, `events_total`), bukan disembunyikan.
    Penghapusan akun auth perangkat dilakukan setelah data terhapus; jumlah yang
    gagal dilaporkan apa adanya.
  - `ChildDataRepository` + `ParentApi.childDataExport/deleteChildData` + DTO
    `ChildDataDeleteResponse` + binding Hilt. Ekspor di klien memakai
    `ResponseBody` mentah (bukan DTO) supaya field yang belum dikenal aplikasi
    tidak terbuang saat berkas ditulis; berkas kosong / bukan JSON →
    `LoadResult.Failure`, bukan berkas "kosong". Nama berkas dibersihkan
    (`ExportFileName.of`) — nama anak berasal dari isian orang tua, `../` tidak
    boleh menjadi path. Penghapusan yang berhasil mengosongkan `ProfileStore`
    (`setChild(null, null)`); yang gagal tidak.
  - Tab **Lainnya** dapat baris **Data anak** → layar `ChildDataScreen`: pilih
    anak, tombol **Ekspor data** (berkas disimpan lewat pemilih berkas sistem/SAF
    `CreateDocument`, tanpa izin penyimpanan dan tanpa FileProvider), dan **Hapus
    permanen data anak** dengan dialog konfirmasi. `deviceAccountsFailed > 0`
    disebut apa adanya di layar — menyembunyikannya membuat orang tua mengira
    penghapusan tuntas (Larangan L8).
  - 26 unit test baru (`ChildDataRepositoryTest` 13,
    `ChildDataViewModelTest` 13; fake `ParentApi` diperbarui di empat test lama).
    Uji mutasi: pesan "tersimpan" yang dipaksa muncul saat ekspor dibatalkan dan
    pesan "dihapus permanen" yang dipaksa muncul saat akun perangkat gagal
    dihapus — keduanya membuat test gagal.
  - `API.md` §6b + baris tabel otorisasi §7, `DATABASE.md`
    §3.1/§5.1/§5.2/§5.5/§7, `ROADMAP.md` (Fase 2 + celah 10),
    `RANCANGAN.md` §10.1, `SECURITY-PRIVACY.md` §5/§7, `STRUKTUR.md`.
  - Diverifikasi di Postgres lokal `penjaga_test`: anak + app_rules + schedules +
    app_events + usage_daily + alerts semuanya 0 setelah `delete_child_data`,
    `audit_log` berisi satu baris `action='delete'`, panggilan kedua → `null`.
    Edge Function lolos `esbuild`; belum diuji terhadap Supabase nyata (celah 1).
- **Persetujuan privasi kini tercatat di server (FR-01 AC2, UU PDP)** —
  `RANCANGAN.md` §10.1, `PRD.md` FR-01 AC2, dan `SECURITY-PRIVACY.md` §2 sudah
  menjanjikan persetujuan orang tua **dicatat** (versi kebijakan + waktu +
  identitas pemberi), tetapi centang "Saya setuju Kebijakan Privasi & UU PDP" di
  layar masuk hanya hidup di memori lalu hilang. Tidak ada bukti siapa menyetujui
  versi mana, kapan — padahal persetujuan itu adalah dasar pemrosesan data anak.
  Sekarang:
  - Migrasi `0010`: tabel `privacy_consents` (`user_id`, `policy_version`,
    `consented_at`, `consented_email`, `unique (user_id, policy_version)`),
    RLS hanya-baca untuk baris sendiri **dan** hanya sesi pengguna
    (`current_device_id() is null`), tanpa policy tulis sama sekali — satu-satunya
    penulis adalah Edge Function lewat service role. Trigger
    `trg_privacy_consents_audit` mencatat setiap persetujuan ke `audit_log`.
  - Edge Function `privacy-consent`: `POST /privacy-consent` (mencatat, idempoten
    lewat `ignoreDuplicates`) dan `GET /privacy-consent` (riwayat + versi yang
    dikenal server). Identitas pemberi diambil dari **sesi terverifikasi**
    (`claims.sub` + email akun), bukan dari body; `consented_at` memakai jam
    server. Versi **berasal dari klien** — server tidak menaikkannya ke versi
    terbaru, karena mencatat "versi 2" untuk orang yang membaca teks versi 1
    adalah catatan palsu.
  - `PrivacyConsentRepository` (+ `PrivacyPolicy.VERSION = "1"`, `ConsentStatus`
    dengan `recordedForAppVersion`), `ParentApi.consentStatus/recordConsent` +
    DTO, binding Hilt.
  - `SignInViewModel` mencatat persetujuan tepat setelah `signIn`/`signUp`
    berhasil. **Bila pencatatan gagal, sesi lokal dibatalkan lagi** — tanpa itu
    orang tua bisa menutup lalu membuka aplikasi dan langsung masuk dengan
    persetujuan yang tak pernah tersimpan. Pesannya menyebut "belum tersimpan"
    dan langkah berikutnya, dan sandi tidak tertinggal di state.
  - Tab **Lainnya** kini berupa daftar tujuan (`MoreScreen`) dengan baris-baris
    yang benar-benar berfungsi — "Perangkat anak" dan "Privasi & persetujuan"
    (menyusul "Data anak" di entri FR-15 di atas). Baris lain dari desain (Filter
    web, Notifikasi, Kata sandi proteksi) **tidak** ditampilkan sebagai baris
    mati; ada catatan jujur bahwa fiturnya belum ada (Larangan L8).
  - Layar **Privasi & persetujuan** (`PrivacyScreen`): status versi aplikasi
    tercatat/belum, tombol "Setujui versi ini", dan riwayat persetujuan dengan
    tanggal utuh (`ConsentDateFormat`, bukan "3 hari lalu" — catatan kepatuhan
    harus bisa disebutkan tepat kapan). Galat pemuatan ditampilkan sebagai galat,
    bukan sebagai "belum ada persetujuan".
  - 35 unit test baru (`PrivacyConsentRepositoryTest` 8,
    `ConsentRequestSerializationTest` 2, `SignInViewModelTest` +5,
    `PrivacyViewModelTest` 6, `ConsentDateFormatTest` 4, fake `ParentApi`
    diperbarui di tiga test lama).
  - `API.md` §6a (kontrak + alasan), `DATABASE.md` §3.2/§4.3/§5.4, `ROADMAP.md`
    celah 5, `RANCANGAN.md` §10.1, `SECURITY-PRIVACY.md` §2/§4/§5/§7,
    `KOLABORASI.md` B5, `STRUKTUR.md`.
  - Diverifikasi di Postgres lokal `penjaga_test`: insert ulang tidak membuat
    baris kembar, `audit_log` terisi, `policy_version = 'abc'` ditolak CHECK.
    Edge Function lolos `esbuild`; belum diuji terhadap Supabase nyata (celah 1).
- **Retensi event mentah + pembersihan alert berjalan (celah 9 sisa, NFR-02)**
  — `DATABASE.md` §6 sudah menjanjikan `prune_events` ("hapus event > 30 hari")
  dan `purge_old_alerts` ("hapus alert > 90 hari"), tetapi keduanya belum pernah
  ada: nama aplikasi + jam pemakaian anak tersimpan selamanya. Sekarang:
  - Migrasi `0009`: `job_prune_events()` menghapus `app_events` + `web_events`
    yang lebih tua dari masa retensi (harian 03:30 WIB, setelah
    `repair_usage_daily` selesai); `job_purge_old_alerts()` menghapus `alerts`
    > 90 hari (03:45 WIB).
  - `event_retention_days()` — satu sumber kebenaran retensi, 7..30 hari
    (PRD FR-04 AC3), diatur tanpa migrasi lewat
    `alter database … set app.event_retention_days = '14'`. Nilai di luar
    rentang **dijepit**, dan nilai rusak (`'abc'`) jatuh ke bawaan 30 — job
    pembersih yang gagal berjalan karena salah konfigurasi berarti data anak
    tersimpan selamanya.
  - **`aggregate_usage_range` tidak lagi bisa menurunkan angka.** Begitu event
    mentah benar-benar dipangkas, hitung ulang dari event yang sebagian sudah
    dihapus menghasilkan angka lebih kecil lalu menimpa `usage_daily` yang dulu
    benar — laporan orang tua berubah mundur tanpa sebab yang terlihat
    (Larangan L8). Kini `greatest(usage_daily.total_ms, excluded.total_ms)`.
    Konsekuensi yang diterima: angka yang terlanjur terlalu tinggi karena bug
    tidak bisa diperbaiki lewat hitung ulang.
  - Hak eksekusi: `public`/`anon`/`authenticated` dicabut, hanya `service_role`
    + pemilik database — `job_prune_events()` menghapus data semua keluarga dan
    tidak boleh bisa dipanggil lewat RPC PostgREST.
  - Diverifikasi di Postgres lokal: event Oktober terhapus sementara event
    Desember utuh, `web_events` lama terhapus, alert lama terhapus, dan angka
    `usage_daily` lama bertahan setelah `aggregate_usage_range` dipanggil ulang.
- **Orang tua dapat membuat, mengubah, dan menghapus jadwal dari aplikasi
  (FR-08)** — sebelumnya tab Jadwal hanya menampilkan jadwal yang tersimpan di
  server; jam belajar/tidur harus disisipkan langsung ke database. Sekarang:
  - Edge Function baru `schedules` (migrasi `0008`): `POST /schedules?child_id=`
    (buat), `PUT /schedules/{id}` (keadaan lengkap), `DELETE /schedules/{id}`
    (hapus). Validasi: `name` 1..60, `days` himpunan tak kosong 1..7 (dedup +
    diurutkan), `start_time`/`end_time` `HH:MM`, `mode` ∈
    `lock_all|allow_only`, `allowed_packages` **dilarang** untuk `lock_all` dan
    **wajib** minimal satu untuk `allow_only` (400), maksimal 20 jadwal per
    anak. Kepemilikan diperiksa lewat baris jadwal itu sendiri
    (`children → families → owner_id`); `PUT`/`DELETE` tidak menerima `child_id`
    dari klien. Versi kebijakan dibaca setelah menulis karena trigger 0003 sudah
    menaikkannya.
  - **Sakelar aktif/nonaktif per jadwal**: kolom `schedules.enabled` (bawaan
    `true`) dan `Schedule.enabled` di `core-policy`. `isActiveAt` mengembalikan
    `false` lebih awal bila jadwal nonaktif — diperiksa di engine, bukan hanya
    server, agar snapshot offline ikut menghormati sakelar. Snapshot dan klien
    lama tanpa field ini dibaca `true` (lebih baik mengunci daripada membebaskan
    anak dari jadwal yang tidak pernah dimatikan orang tua).
  - `PUT` memakai `enabled` yang tersimpan bila klien tidak mengirimnya, jadi
    aplikasi versi lama tidak menyalakan jadwal yang sengaja dimatikan.
  - Tab **Jadwal** app orang tua: tombol `+`, sakelar per baris (optimistis +
    dikembalikan bila server menolak), chip hari, ringkasan hari + rentang jam,
    dialog jadwal (nama, hari, jam mulai/selesai, mode, pemilih aplikasi yang
    diizinkan, tombol Hapus saat menyunting). Pemilih aplikasi hanya memuat app
    berstatus `allowed` karena jadwal diperiksa **sebelum** aturan per-aplikasi
    di `PolicyEngine` — paket yang diblokir di allowlist jadwal akan terbuka
    selama jadwal berlaku.
  - 35 unit test baru (total: `ScheduleRepositoryTest` 22,
    `ScheduleViewModelTest` 19, `ScheduleDaysLabelTest` 9,
    `PolicyMapperTest` 18, `PolicySnapshotCodecTest` 12,
    `PolicyEngineTest` 38).
- **`protection_ok` kini memeriksa izin, bukan hanya "aturan tersimpan"** —
  sebelumnya heartbeat mengirim `protection_ok = true` begitu snapshot aturan ada.
  Anak yang mencabut izin Akses penggunaan tetap terlapor "terlindungi" padahal
  durasi pemakaian tidak bisa dibaca dan batas waktu tidak pernah tercapai.
  Sekarang:
  - `DeviceStatusSource` mendapat `usageAccessGranted()` (lewat `AppOpsManager`
    `OPSTR_GET_USAGE_STATS`, sama dengan layar onboarding) dan
    `notificationsEnabled()`; `protection_ok = appliedVersion > 0 && keduanya`.
    "Tidak bisa ditanya" dilaporkan `false`, bukan `true`.
  - `GET /children` meneruskan `protection_ok` per anak: `true` hanya bila
    **semua** perangkat anak itu melapor `true`, `null` bila belum ada perangkat
    yang pernah melapor (bukan `false` — "belum tahu" ≠ "tidak terlindungi").
  - Beranda berhenti menyebut "Anak Anda terlindungi" saat perangkat yang masih
    melapor mengirim `protection_ok = false`: judul menjadi "Izin di HP anak
    perlu diperiksa" plus catatan cara memperbaikinya. Perhenti laporan diperiksa
    lebih dulu karena cron `flag_offline_devices` juga menyetel
    `protection_ok = false` untuk HP yang mati — menyebut izin dicabut di situ
    adalah sebab yang salah (Larangan L8).
  - 8 unit test baru (`DeviceHeartbeatTest` 4, `HomeUiStateTest` 4).
- **Batas pemakaian total semua aplikasi per hari (FR-09)** — batas harian
  sebelumnya hanya ada per aplikasi, sehingga anak yang berpindah-pindah aplikasi
  bisa memakai HP sepanjang hari tanpa satu pun batas tercapai. Sekarang:
  - Tabel baru `daily_limits` (migrasi `0007`) — satu baris per anak, kolom
    `daily_limit_min` 1..1440 atau `NULL` (belum ditetapkan). Tabel sendiri, bukan
    kolom `children`, supaya perubahan batas naik `policy_meta.version` dan
    tercatat di `audit_log` lewat `trg_daily_limits_ver`/`trg_daily_limits_audit`
    seperti aturan lain; RLS owner + device_read.
  - `PUT /policy/daily-limit?child_id=<uuid>` (Edge Function
    `policy-daily-limit`) — body `{ "daily_limit_min": 120 }` atau `null` untuk
    menghapus. Nilai di luar 1..1440 ditolak `400`. Field yang tidak dikirim =
    hapus batas (`explicitNulls = false` di klien). `GET /policy` mengembalikan
    `daily_limit_min` (null = belum ditetapkan).
  - `PolicyEngine` langkah 7: batas total diperiksa **sebelum** aturan
    per-aplikasi, jadi aplikasi berstatus `allowed` ikut terkunci saat jatah total
    habis (`ReasonCode.TOTAL_DAILY_LIMIT_REACHED`). Diblokir orang tua tetap
    diperiksa lebih dulu agar sebabnya tidak tertukar. Tambahan waktu
    (`EXTRA_TIME_TARGET = "waktu-bermain"`) melonggarkan batas total dan batas
    `limited`, tetapi tidak membuka aplikasi yang diblokir orang tua.
    `PolicyInput.dailyLimitMs` dihapus; batas per aplikasi selalu dari
    `rules.appLimitsMs`/`categoryLimitsMs`, batas total dari `rules.dailyLimitMs`
    dengan `totalUsageTodayMs`.
  - Tab **Jadwal** orang tua kini layar sungguhan (`ScheduleScreen`), bukan
    placeholder: kartu "Batas waktu harian — Total semua aplikasi" dengan dialog
    30/60/120/240 menit + isian bebas, dan daftar jadwal yang dibaca dari `/policy`
    yang sama dengan HP anak (`ScheduleRepository`). Perubahan optimistis
    dikembalikan dan dialog tetap terbuka bila server menolak.
  - Launcher tidak lagi memakai batas total bawaan: `LauncherUiState.dailyLimitMs`
    = `null` bila orang tua belum menetapkannya, dan kartu sisa waktu menyebut
    "Orang tua belum menetapkan batas waktu harian." (Larangan L8). Layar blokir
    menyebut "Batas semua aplikasi" untuk blokir total (`blockedTimeFacts`),
    bukan batas aplikasi yang tidak ada hubungannya dengan sebab blokir.
- **Batas harian per aplikasi kini dapat diatur orang tua (FR-09)** —
  `daily_limit_min` sebelumnya ditolak server (`not_implemented`) dan launcher
  memakai batas bawaan yang tidak pernah ditegakkan. Sekarang:
  - `PUT /policy/app-rules` menerima `daily_limit_min` **hanya** untuk
    `status = "limited"`, bilangan bulat 1..1440. Status lain yang membawanya
    ditolak `400` karena `allowed` langsung menghasilkan ALLOW di `PolicyEngine`
    (batasnya tidak akan pernah ditegakkan) dan `blocked` sudah tertutup tanpa
    angka — menyimpannya berarti menjanjikan fitur yang tidak berjalan (Larangan
    L8). `limited` tanpa angka juga ditolak.
  - Karena klien memakai `explicitNulls = false`, payload diperlakukan sebagai
    **keadaan lengkap satu paket**: field yang tidak dikirim = tanpa batas.
    Menghapus batas = kirim `status = "allowed"` tanpa `daily_limit_min`.
  - Tab **Aplikasi** mendapat dialog batas harian (pilihan cepat 15/30/60/120
    menit + isian bebas), keterangan baris mengikuti desain ("Diizinkan · 1
    jam/hari", "Diizinkan · tanpa batas", "Belum diatur"), dan batas dihapus saat
    sakelar dimatikan. Perubahan optimistis: baris dikembalikan dan dialog tetap
    terbuka bila server menolak, jadi daftar tidak pernah menampilkan batas yang
    tidak tersimpan.
  - `AppRulesRepository.setLimit` memvalidasi rentang sebelum memanggil server;
    `setStatus(Dibatasi)` ditolak karena server menolak `limited` tanpa angka.
  - 23 unit test baru (`AppRulesRepositoryTest` 8, `AppRuleUpdateSerializationTest`
    2, `AppRuleNoteTest` 7, `AppsLimitViewModelTest` 6).
- **Pencatatan pemakaian nyata lewat `UsageStatsManager` (FR-04)** — sebelumnya
  satu-satunya sumber pemakaian adalah ketukan ikon di launcher, sehingga waktu
  anak di dalam aplikasi lain tidak pernah terhitung: "waktu bermain terpakai"
  selalu jauh di bawah kenyataan dan batas waktu tidak pernah tercapai.
  - `UsageSessionMath` (murni, 13 test) mengubah event foreground/background
    menjadi sesi lalu memotongnya per jendela polling dan per hari lokal. Sesi
    yang masih berjalan dihitung sampai waktu pembacaan; event background tanpa
    pasangan foreground diabaikan karena durasinya tidak bisa diketahui (Larangan
    L8). Sesi yang menyeberang tengah malam dipecah ke dua hari.
  - `DefaultUsageStatsCollector` membaca `UsageStatsManager` sejak titik akhir
    pembacaan terakhir (`UsageCursorStore`, SharedPreferences) dan menulis ke
    `daily_usage` + antrian `app_events` sekaligus. Titik akhir baru maju setelah
    pencatatan berhasil, jadi proses yang mati di tengah jalan tidak menghilangkan
    pemakaian. Tanpa izin Akses penggunaan, kolektor mengembalikan
    `CollectResult.NoPermission` — bukan `0 menit` (Larangan L8).
  - Waktu memakai launcher sendiri tidak dihitung sebagai waktu bermain.
- **Layanan latar depan + pemulihan setelah reboot** — launcher hanya hidup saat
  anak di layar utama, sedangkan pemakaian sebenarnya terjadi di aplikasi lain.
  `MonitorService` (foreground service, tipe `specialUse`) membaca pemakaian dan
  mengirim antrian event tiap 60 detik; `BootReceiver` menjalankannya kembali
  setelah `BOOT_COMPLETED`/`MY_PACKAGE_REPLACED` supaya mematikan HP bukan jalan
  pintas menghentikan pencatatan. Notifikasi tetap ada sesuai RANCANGAN §1.3
  (transparansi) dan menyebut "izin belum diberikan" apa adanya bila memang belum.
- **Pengiriman event ke `POST /events/batch`** — `EventUploader`
  (`DefaultEventUploader`) mengirim batch maksimal 200 event, hanya menandai
  terkirim setelah server menjawab 2xx (at-least-once; server dedup lewat
  `event_id`), menyegarkan token perangkat lebih dulu, dan membaca
  `applied_policy_version` dari `policy_snapshot`. Dipanggil dari
  `MonitorService` (tiap 60 detik, memenuhi FR-04 AC2 "< 5 menit") dan dari
  `EventUploadWorker` sebagai jaring pengaman bila layanan dimatikan sistem.
- **Layar onboarding izin (FR-03)** — meminta izin yang **benar-benar dipakai**
  saat ini: Akses penggunaan (wajib — tanpa itu durasi tidak bisa diukur),
  Notifikasi, dan Optimasi baterai (keduanya opsional). Aksesibilitas dan
  Administrator perangkat sengaja belum dicantumkan: meminta izin sensitif
  sebelum fiturnya ada melanggar Larangan L8 dan prinsip hak akses minimal.
  Keadaan izin dibaca ulang saat layar kembali aktif, jadi centangnya langsung
  berubah setelah orang tua kembali dari Pengaturan sistem. "Lanjut tanpa izin"
  disimpan (`OnboardingStore`) agar layar tidak muncul terus-menerus.
- **Grant izin sementara berakhir tepat waktu (FR-07 AC3)** — sebelumnya grant
  baru disaring saat `/policy` dijawab server, sehingga bila jaringan putus
  aplikasi yang izinnya sudah habis tetap bisa dibuka melewati batas yang
  diberikan orang tua. `LauncherViewModel` kini memakai satu sumber waktu
  (`UsageClock`) untuk semua evaluasi aturan dan menjadwalkan penyaringan ulang
  tepat saat grant terdekat habis — tanpa menunggu polling. Penegakan tetap
  terjadi saat ikon ditekan, jadi daftar ikon yang basi pun tidak membuka aplikasi.
- **Alur kerja 2 orang dengan gerbang konfirmasi** — `KOLABORASI.md` menetapkan
  kepemilikan file (bukan fase), paket kerja kontributor (agen anak) dan pemilik
  (orang tua + server), serta definisi "disetujui". Ditambah pengganti mekanis
  karena **branch protection tidak tersedia** di repo private akun GitHub free
  (terverifikasi: `GET /branches/main/protection` → 403):
  - `.github/workflows/pr-only.yml` — push ke `main` yang bukan dari PR membuat
    job merah; PR yang menyentuh wilayah pemilik tanpa label `izin-kontrak` juga
    merah.
  - `.github/CODEOWNERS` — setiap PR otomatis meminta review pemilik.
  - `.github/pull_request_template.md` — memaksa bagian "Cara uji" dan checklist
    kejujuran (Larangan L8) di setiap PR.
  Dokumen ini **tidak** mengklaim bahwa merge terkunci mesin; lihat §8.
- **Heartbeat perangkat (lapor diri ke server)** — `last_seen` di server dulu hanya
  terisi sekali saat pairing lalu membeku, sehingga cron `flag_offline_devices`
  (ambang 45 menit) menandai HP anak yang **hidup** sebagai offline dan orang tua
  menerima peringatan palsu.
  - `HeartbeatWorker` mengirim laporan tiap 15 menit lewat WorkManager, jadi tetap
    berjalan saat anak berada di dalam aplikasi lain. Launcher juga melapor tiap
    10 menit selama layar tampil.
  - Identitas perangkat kini disimpan di sesi (`DeviceSession.deviceId`). Tanpa itu
    laporan tidak bisa menyebut perangkat mana, dan `deviceId` juga hilang setiap
    token disegarkan — bug yang membuat heartbeat mati setelah ±1 jam.
  - `battery_pct` dikirim `null` bila sistem tidak melaporkannya (bukan `0`), dan
    `protection_ok` hanya `true` bila aturan orang tua benar-benar tersimpan.
  - `applied_policy_version` dibaca dari `policy_snapshot`, bukan dari argumen
    pemanggil: angka itu harus mencerminkan aturan yang benar-benar diterapkan.
  - Beranda orang tua menampilkan **"Terakhir melapor"** (`LastSeenFormat`). Baris
    itu tidak muncul bila server belum pernah menerima laporan — lebih baik diam
    daripada menampilkan waktu karangan. Istilah "terakhir terlihat" sengaja tidak
    dipakai: aplikasi ini tidak memantau layar anak (`ADR-008`).

- **Layar blokir ramah anak (FR-06)** — tersambung ke launcher dan menyebut sebab
  yang sebenarnya.
  - `LauncherFilter.entries()` mengembalikan `LauncherEntry` berisi `PolicyResult`,
    sehingga launcher tahu **mengapa** sebuah aplikasi terkunci. Aplikasi berstatus
    `LIMITED` yang waktunya habis kini tetap tampil (sebelumnya ikonnya **hilang
    sama sekali**, jadi anak tidak punya jalan meminta tambahan waktu).
  - `blockReasonText()` menerjemahkan setiap `ReasonCode` menjadi judul + kalimat
    sendiri. Dulu judulnya selalu "Waktu bermain habis", termasuk saat aplikasi
    diblokir orang tua atau jadwal — anak lalu menunggu sampai besok untuk hal yang
    tidak akan berubah.
  - `BlockScreen` menerima `requestStatus`/`requestInFlight`/`requestSent`: tombol
    "Minta izin" memberi kabar dan tidak bisa ditekan berulang.
  - Tombol Back fisik di layar blokir kembali ke Home, bukan keluar aplikasi
    (FR-06 AC3).
  - Pemakaian aplikasi kini dicatat saat ikon ditekan (`UsageTracker.reportForeground`),
    sehingga "waktu bermain terpakai" tidak lagi selalu 0 menit.

- **Layar blokir menampilkan angka yang membuat aplikasi terkunci** — kartu fakta
  ("Batas hari ini", "Sumber batas") sesuai `desain/ui/anak-blokir.png`, memakai
  data nyata perangkat. Saat batasnya masih bawaan aplikasi, itu ditulis apa adanya
  ("Bawaan aplikasi") agar anak dan orang tua tidak mengira orang tua menetapkan
  angka itu.
- **Layar blokir hilang sendiri setelah orang tua menyetujui** — orang tua bisa
  menyetujui permintaan izin **selagi** anak masih menatap layar blokir. Dulu izin
  sudah masuk tetapi layar tetap berkata "sedang dikunci", sehingga anak mengira
  permintaannya diabaikan dan harus keluar-masuk launcher untuk tahu. Kini setiap
  aturan dimuat ulang, aplikasi yang sedang diblokir dievaluasi ulang
  (`refreshBlockedApp`): bila sudah boleh, layar blokir ditutup dan aplikasinya
  dibuka lewat `openRequested` (sekali saja, lalu `consumeOpenRequest`). Sebab
  blokir juga ikut diperbarui bila keadaannya berubah (mis. jam belajar mulai).
- **Aturan orang tua berlaku < 10 detik (FR-05 AC2)** — launcher menarik `/policy`
  tiap 5 detik selama layar tampil dan berhenti saat layar tidak terlihat
  (`startPolling`/`stopPolling`). Sebelumnya aturan hanya dimuat saat resume,
  sehingga orang tua bisa memblokir aplikasi tetapi anak masih bisa membukanya
  sampai keluar-masuk launcher. Muat aturan kini diserialkan (`Mutex`) agar
  permintaan tidak tumpang-tindih dan jawaban lama tidak menimpa aturan baru.
  *(diverifikasi di emulator: `PUT /policy/app-rules` → ikon hilang dalam 6,2 detik)*

### Fixed
- **Gerbang pemeriksaan Android terlewati diam-diam karena SIGPIPE** —
  `has_kt()`/`has_sql()` di `automasi/check.sh` memakai `find … | grep -q .`.
  `grep -q` keluar pada kecocokan pertama sehingga `find` menerima SIGPIPE
  (exit 141); dengan `set -o pipefail` seluruh pipa dianggap gagal, `has_kt`
  bernilai salah, dan **blok lint + unit test + gerbang cakupan core-policy
  dilewati** sementara skrip tetap mencetak `LULUS` — padahal ada 211 berkas
  `.kt` di repo. Pola yang sama ada di `grep -qi ktlintCheck`,
  `grep -qi jacocoTestReport`, serta tiga langkah `ci.yml`
  (design-detector, graphify, ktlint). Semuanya diganti: `find … -print -quit`
  di dalam `$( )` (tanpa pipa) dan keluaran Gradle ditampung ke variabel lalu
  di-`grep` lewat here-string. *(terbukti: `has_kt` mengembalikan 141 sepuluh
  kali berturut-turut sebelum perbaikan; sesudahnya `check.sh` menjalankan
  lint, unit test, dan gerbang 93,9%)*
- **Respons DNS menyalin pointer kompresi query apa adanya** —
  `DnsPacket.buildNxDomainResponse()`/`buildAddressResponse()` menyalin byte
  question mentah dari query. Bila query memakai pointer kompresi RFC 1035,
  offset pointer itu menunjuk posisi di paket **query** dan menjadi liar di
  paket respons yang lebih pendek (probe: pointer `0xC016` → target 14199 pada
  paket 22 byte): resolver menolak respons atau menafsirkan nama lain sehingga
  pemblokiran gagal. Question kini di-encode ulang dari domain yang sudah
  dinormalisasi lewat `encodeQuestionSection()`, dan `parseQuery()` menolak
  pointer yang menunjuk ke dalam header DNS (`target < DNS_HEADER_SIZE`).
- **Entri blocklist paling umum menutupi entri paling spesifik** —
  `DomainBlocklist.match()` mengembalikan kecocokan **pertama** padahal
  penelusuran trie berjalan dari TLD ke dalam. Akibatnya `badsite.example.com`
  (kategori `adult`) tertutup oleh induknya `example.com` (kategori `ads`):
  kategori salah, dan pengecualian `ALLOWED` untuk kategori `adult` tidak
  pernah berlaku. Kini entri paling spesifik yang dikembalikan.
- **Apex YouTube lolos dari pembatasan SafeSearch** — `YOUTUBE_DOMAINS` hanya
  memuat `www.youtube.com`/`m.youtube.com`/`www.youtube-nocookie.com`. Anak
  cukup mengetik `youtube.com` (tanpa `www.`) atau `music.youtube.com` untuk
  melewati pembatasan video. Apex `youtube.com`, `music.youtube.com`, dan
  `youtube-nocookie.com` kini ikut ditangani.
- **Deteksi manipulasi jam mati total setelah reboot** —
  `TrustedTimeTracker.evaluateAfterReboot()` tidak pernah memindahkan jangkar
  ke sesi boot baru, sehingga `isRebootDetected` bernilai `true` untuk
  selamanya dan seluruh evaluasi berhenti di jalur pasca-reboot: deteksi
  `CLOCK_MOVED_*` tidak pernah berjalan lagi. Anak cukup me-reboot HP lalu
  memajukan jam untuk melewati jadwal tanpa terdeteksi. Jangkar kini disimpan
  ulang ke sesi boot baru setelah reboot yang wajar.
- **`setPin()`/`registerOtp()` melaporkan berhasil padahal gagal menyimpan
  (fail-open)** — `EncryptedPinStore` menelan kegagalan enkripsi (mis.
  AndroidKeyStore terkunci) tanpa sinyal, sehingga `DefaultPinGateManager`
  mengembalikan `true` padahal PIN tidak pernah tersimpan. Orang tua mengira
  kunci anti-hapus sudah aktif, padahal layar proteksi masih memakai PIN lama
  atau belum punya PIN sama sekali (Larangan L6). Keduanya kini membaca balik
  rekaman yang baru disimpan dan membandingkannya penuh dengan yang diharapkan
  (agar rekaman lama yang tertinggal tidak dianggap keberhasilan).
- **Banner jadwal sepanjang hari tetap menyala sampai pagi berikutnya** —
  `ActiveScheduleResolver.nextBoundaryDelayMs()` menghitung jadwal
  `startTime == endTime` sebagai "08:00 sampai 08:00 besok", padahal
  `Schedule.isActiveAt` memperlakukannya sebagai aktif sepanjang hari kalender
  itu saja. Banner jadi menampilkan alasan yang sudah tidak berlaku pukul
  00:00–08:00 (Larangan L8). Batasnya kini awal hari → awal hari berikutnya.
- **Jadwal lintas tengah malam bocor ke malam berikutnya** — `Schedule.isActiveAt`
  memeriksa `dayOfWeek in days` sekali di awal lalu menerima `t >= startTime`
  untuk hari apa pun. Jadwal Selasa 21:00–06:00 karena itu mengunci HP anak
  **setiap malam sepanjang minggu**, bukan hanya Selasa malam. Kini rentang
  lintas tengah malam dipecah menjadi dua bagian yang harinya berbeda (malam
  hari mulainya + pagi setelahnya), dan `startTime == endTime` punya cabang
  sendiri (sebelumnya `t >= start || t < end` selalu benar untuk hari apa pun).
- **Test batas hari lolos di laptop WIB tetapi gagal di CI (UTC)** —
  `DefaultUsageStatsCollector` memakai `ZoneId.systemDefault()` alih-alih zona
  dari `UsageClock` yang disuntik, sehingga test yang menganggap
  `Asia/Jakarta` hanya lulus bila zona mesin kebetulan WIB. Tiga test
  `UsageStatsCollectorTest` merah di runner GitHub (UTC). Kini zona diambil dari
  `clock.zone()` — sumber yang sama dengan `RoomUsageTracker` — dan ada test
  khusus yang menyuntik zona `America/Los_Angeles` sehingga kegagalan ini
  tertangkap di mesin zona mana pun. Seluruh suite dijalankan di 5 zona
  (UTC, WIB, Los Angeles, Kiritimati, Kathmandu) dan hijau.
- **Laporan harian orang tua tidak pernah memuat hari berjalan (celah 9)** —
  Beranda meminta `GET /reports/daily` untuk **hari ini**, sedangkan
  `job_aggregate_usage_daily` hanya meringkas event **hari kemarin** sekali sehari
  (01:00 WIB). "Aktivitas hari ini" karena itu selalu kosong sepanjang hari
  meskipun event sudah masuk `app_events` (FR-04 AC1/AC2). Tiga perubahan:
  - `events-batch` langsung memanggil `aggregate_usage_range` untuk anak pemilik
    token pada rentang hari di batch itu (dibatasi 7 hari terakhir) setelah event
    tersimpan, sehingga laporan hari berjalan terisi dalam hitungan detik.
    Kegagalan agregasi tidak menggagalkan penerimaan event — cron
    `aggregate_usage_daily` (kini tiap 15 menit) menghitungnya ulang.
  - `app_events.local_day` (kolom baru, migrasi `0006`) diisi tanggal lokal
    perangkat yang dikirim klien sebagai `local_day`; agregasi mengelompokkan
    hari dengan `coalesce(local_day, tanggal UTC)`. Sebelumnya pengelompokan
    memakai tanggal UTC, jadi pemakaian 00:00–07:00 WIB tampil sebagai hari
    kemarin. Perangkat/klien lama yang tidak mengirim `local_day` tetap dilayani
    dengan perkiraan tanggal UTC.
  - Cron harian baru `repair_usage_daily` (03:00 WIB, 7 hari) memperbaiki hari
    lama saat HP anak offline beberapa hari lalu mengirim antriannya (FR-04 AC4).
- **Antrian event hilang saat skema Room naik versi** — `DatabaseModule` memakai
  `fallbackToDestructiveMigration()`, sehingga kenaikan versi menghapus seluruh
  database termasuk `event_queue` yang **belum terkirim** — bertentangan dengan
  prinsip at-least-once `EventUploader`. Diganti migrasi eksplisit
  `PenjagaMigrations.MIGRATION_2_3` (`ALTER TABLE event_queue ADD COLUMN localDay
  TEXT`), dan `PenjagaMigrationsTest` menjaga agar setiap kenaikan versi punya
  migrasi yang cocok dengan skema ekspor Room.
- **Event aplikasi tidak pernah sampai ke server karena nama field salah** —
  `EventItem.packageName` terserialisasi sebagai `packageName`, sedangkan Edge
  Function `events-batch` membaca `package_name` dan kolomnya bernama
  `package_name`. Server menerima `undefined` dan insert gagal. Kini memakai
  `@SerialName("package_name")`, dan `API.md` §3 diperbaiki (dokumen sebelumnya
  menulis `"package"`). Dijaga oleh `EventsBatchSerializationTest` yang memeriksa
  JSON sungguhan — bukan field Kotlin, karena di memori bug ini tidak terlihat.
- **Potongan pemakaian kemarin tercatat di hari ini** — `UsageTracker.recordUsage`
  menurunkan hari dari waktu akhir potongan, padahal sesi yang menyeberang tengah
  malam sudah dipecah dua oleh `UsageSessionMath`. Potongan kemarin berakhir tepat
  di tengah malam (= awal hari ini), sehingga 30 detik milik kemarin muncul sebagai
  pemakaian hari ini dan "waktu bermain" langsung terpakai padahal harinya baru
  mulai. `recordUsage` kini menerima `day` dari pemanggil.
- **Kartu Beranda tetap hijau "Anak Anda terlindungi" padahal HP anak berhenti
  melapor** — `LastSeenFormat.isStale()` sudah ditulis (ambang 45 menit, sama
  dengan cron server) tetapi tidak pernah dipakai. Perangkat yang mati atau
  aplikasinya dihentikan tetap tampil sebagai terlindungi, dan orang tua berhenti
  memeriksa. Kini kartu menyebut "HP anak belum melapor lagi" beserta waktunya.
  Ketiadaan waktu (`lastSeenAt = null`) tetap **tidak** dianggap basi: tidak ada
  data bukan bukti perangkat mati.
- **Hitungan pemakaian tidak pernah kembali ke nol setelah tengah malam** —
  `RoomUsageTracker` mengunci tanggal **sekali saat flow dibuat**. Launcher anak
  adalah layar Home yang hidup berhari-hari, jadi setelah tengah malam ia terus
  membaca baris **kemarin**: "waktu bermain terpakai" tetap penuh dan anak tetap
  terkunci padahal harinya sudah berganti (FR-09 AC2). Tanggal kini dievaluasi
  ulang setiap tengah malam (`DayBoundary`), dan tanggal di header launcher ikut
  diperbarui. Riwayat pemakaian lebih dari 30 hari juga dibuang supaya tabel tidak
  tumbuh selamanya.
- **Layar blokir menyebut angka yang tidak ada hubungannya dengan blokirnya** —
  YouTube dengan batas 1 menit diblokir, tetapi layar blokir menampilkan
  "1 jam 10 menit / 1 jam": batas harian **perangkat** dibanding total pemakaian
  **semua aplikasi**. Anak dan orang tua membaca angka itu sebagai sebab blokir,
  padahal bukan (Larangan L8). Kini layar blokir menyebut batas aplikasi itu
  sendiri ("Batas YouTube: 1 menit") dan pemakaiannya, dengan presisi detik
  (`DurationFormat.precise`) supaya 75 detik terlihat melewati batas 60 detik.
  Bila sebabnya bukan waktu (diblokir orang tua, jadwal), tidak ada angka yang
  ditampilkan sama sekali.
- **Laporan heartbeat pertama dari `HeartbeatWorker` berbunyi "perlindungan mati"** —
  worker dijadwalkan tepat saat pairing selesai dan langsung melapor sebelum
  launcher menyimpan aturan pertama, sehingga mengirim `protection_ok=false` dan
  `applied_policy_version=0`. Karena laporan dibatasi 10 menit, angka salah itu
  bertahan di HP orang tua. Worker kini menunggu satu interval sebelum laporan
  pertama; launcher tetap melapor dalam hitungan detik setelah aturan dimuat.
  *(ditemukan di emulator: `ok=False v=0` tepat setelah pairing)*
- **Permintaan izin dari HP anak selalu dijawab "belum terhubung"** —
  `DefaultChildRequestRepository` membaca `child_id` dari `ProfileStore`, padahal
  profil itu hanya diisi di HP orang tua. Akibatnya anak tidak pernah bisa meminta
  izin dan orang tua tidak pernah menerima permintaan. Sekarang `child_id` dibaca
  dari sesi perangkat hasil pairing (`DeviceSessionStore`).
- **Token perangkat kini diperbarui otomatis** — `pair-redeem` memberi *access
  token* Supabase yang berumur ±1 jam tanpa refresh token. Setelah satu jam,
  `GET /policy` dijawab `401` dan **aturan orang tua berhenti sampai ke HP anak
  tanpa galat yang terlihat**: launcher diam-diam memakai simpanan terakhir,
  sehingga perangkat tampak terlindungi padahal aturannya membeku.
  - `DeviceSession` menyimpan `refresh_token` + `expiresAtEpochMs` (skew 60 detik);
    `pair-redeem` mengirim `refresh_token`/`expires_in` dan klien menyimpannya.
  - `DeviceTokenRefresher` memperbarui token sebelum kedaluwarsa. Refresh ditolak
    server (`4xx`) → sesi dihapus dan HP meminta dihubungkan ulang; **offline tidak**
    menghapus sesi (HP hanya sedang tidak ada internet).
  - `ChildPolicyRepository` memperbarui token sebelum `GET /policy`, dan `401`
    diperlakukan sebagai hubungan dicabut: sesi dihapus, aturan tersimpan **tidak**
    dipakai, launcher menampilkan "HP ini sudah tidak terhubung ke akun orang tua".
  - `PolicySource.PairingExpired` membedakan keadaan itu dari `LocalDefault`, agar
    daftar awal bawaan tidak dipakai untuk membuka aplikasi yang sudah diblokir.
  - `MainActivity` app anak mengikuti aliran `paired`, jadi hubungan yang berakhir
    saat aplikasi berjalan langsung kembali ke layar pairing — bukan tetap di
    launcher sampai aplikasi dibuka ulang. Isian kode dikosongkan saat layar pairing
    muncul lagi (kode sekali pakai).
- **Layar masuk orang tua + pairing perangkat** — aplikasi kini bisa dipakai dari
  awal tanpa alat verifikasi. Sebelumnya token hanya terisi lewat kelas bantu uji,
  sehingga tab Aplikasi tidak pernah bisa dipakai orang tua sungguhan.
  - `SignInScreen` + `SignInViewModel` (`app-parent`): mode **Masuk**/**Daftar**,
    pesan galat spesifik per kode Supabase, dan **persetujuan privasi sebagai syarat
    tombol Masuk** (FR-01 AC3). Persetujuan dicatat di perangkat, bukan di server.
  - `PairingScreen` (`app-parent`, tab *Lainnya*): kode 6 digit, sisa waktu dari
    `expires_at` server, tombol salin, dan formulir buat profil anak bila belum ada.
  - `ChildPairingScreen` (`app-child`): memasukkan 6 angka → `pair-redeem` → token
    perangkat. Layar induk berpindah ke launcher hanya setelah token tersimpan.
  - `AuthRepository`/`SupabaseAuthApi`: masuk, daftar, dan **perbarui token otomatis**
    (`refresh_token` + `expiresAtEpochMs`, skew 60 detik).
  - `ParentPairingRepository`/`ChildPairingRepository`: profil anak, buat kode, tukar
    kode, putuskan pairing. Kode dinormalisasi (spasi/strip diabaikan).
  - `PenjagaTextField` + `PairingCodeField` di `core-ui` — enam kotak digit dengan
    `BasicTextField` di belakangnya agar paste dan autofill OTP tetap berjalan.
  - **Tombol Keluar** di tab *Lainnya* dengan dialog konfirmasi.
- **`GET/POST /children`** (Edge Function `children`) — profil anak, keluarga dibuat
  otomatis saat anak pertama ditambahkan. Tanpa ini alur pairing buntu: kode pairing
  butuh `child_id`, dan tidak ada cara membuatnya dari aplikasi.
- **Tab Aplikasi menyegarkan data saat layar kembali aktif** — aturan bisa diubah
  dari perangkat lain dan permintaan izin baru bisa masuk saat orang tua berada di
  aplikasi lain. Data yang sudah tampil tidak dikembalikan ke spinner.
- **"Keluar" tidak lagi menyisakan data akun sebelumnya** — `signOut()` menghapus
  sesi tetapi dulu **tidak** menghapus profil anak lokal, dan ViewModel yang hidup
  selama Activity (`HomeViewModel`, `AppsViewModel`, `PairingViewModel`) masih
  menyimpan nama anak, kode pairing, serta permintaan izin. Orang tua berikutnya
  yang masuk di perangkat yang sama melihat data milik akun sebelumnya. Profil lokal
  kini ikut dihapus, dan layar mengosongkan state-nya saat profil hilang.
- **`BlockScreen` menerima `title` wajib** — sebelumnya judulnya selalu "Waktu
  bermain habis" padahal aplikasi bisa diblokir karena aturan orang tua atau jadwal.
  Layar blokir belum dipasang di app anak (Fase 2), tetapi parameter wajib ini
  mencegah layar blokir pertama tampil dengan sebab yang salah.
- **91 unit test baru**: `AuthRepository` 17, `AuthSession` 8, `DeviceTokenRefresher`
  7, `ChildPolicyRepository` 6, `ChildPairingRepository` 10, `ParentPairingRepository`
  12, format hitung mundur pairing 7, `SignInViewModel` 10, `ChildPairingViewModel` 7,
  `HomeUiState` 4, `HomeViewModel` 4. Total **207 test**.

- **Aturan orang tua kini benar-benar berlaku di HP anak** — sebelumnya tab Aplikasi
  hanya menyimpan aturan ke server; launcher anak tetap memakai `STARTER_ALLOWLIST`
  lokal sehingga perubahan orang tua tidak pernah sampai.
  - `ChildPolicyRepository`: tarik `/policy` → simpan ke Room → pakai simpanan
    terakhir bila offline. Aturan tidak pernah "hilang" saat jaringan mati.
  - `PolicyMapper`: pemetaan `/policy` → `PolicyRules` (aplikasi, kategori, jadwal,
    izin sementara). Data tak jelas → **tutup**, bukan buka.
  - `PolicySnapshotCodec`: serialisasi snapshot yang bentuknya stabil; JSON rusak
    menghasilkan `null` (pemakaian aturan paling ketat), bukan aturan kosong.
  - `DeviceSessionStore`: token perangkat terenkripsi + `child_id`, terpisah dari
    sesi orang tua. `AuthInterceptor` mengirim token mana pun yang tersedia.
  - Launcher memuat aturan **sebelum** menyaring aplikasi, dan memuat ulang setiap
    layar kembali aktif (`LifecycleResumeEffect`) — perubahan orang tua terlihat
    tanpa membuka ulang aplikasi.
  - `LauncherFilter.allowed()` menerima `grants` sehingga "Izinkan 15 mnt" membuka
    aplikasi yang diblokir sampai waktunya habis.
- **`network_security_config` untuk app anak** — sebelumnya hanya ada di app orang
  tua, sehingga permintaan HTTP ke host uji lokal selalu gagal. Build release tetap
  wajib HTTPS.
- **19 unit test baru**: pemetaan policy 13, codec snapshot 8, aturan launcher 8.

### Changed
- `AuthNetworkModule` memakai klien OkHttp/Retrofit **terpisah** dengan qualifier
  (`@AuthHttpClient`, `@AuthRetrofit`): permintaan login hanya membawa `apikey`, tanpa
  `Authorization` milik pengguna. Tanpa pemisahan ini Hilt juga menolak start karena
  `OkHttpClient`/`Retrofit` terikat dua kali.
- `AUTH_BASE_URL` diturunkan dari **asal** `apiBaseUrl` (skema + host + port), bukan
  dengan mengganti string `/functions/v1/`. Cara lama menghasilkan
  `https://example.invalid/` saat diuji dengan server tiruan, sehingga login gagal
  `UnknownHostException`.
- `ParentPairingRepository.children()` mengisi profil lokal bila masih kosong — orang
  tua yang masuk di perangkat baru tidak lagi melihat "Belum terhubung" padahal
  anaknya sudah ada di server.
- `app-child` mengaktifkan `buildConfig` untuk mengirim versi aplikasi saat pairing.
- **Kartu status Beranda memakai bukti nyata** — `GET /children` kini mengirim
  `device_count` + `last_seen_at`, dan `HomeUiState.isProtectionActive` hanya `true`
  bila ada HP anak yang benar-benar pairing. Sebelumnya "Anak Anda terlindungi /
  Aktif" muncul hanya karena profil anak ada, padahal belum ada perangkat yang
  menjalankan aturan — klaim yang belum benar (Larangan L8). Kini tiga keadaan
  dibedakan: belum ada profil, profil ada tetapi HP belum terhubung, dan
  perlindungan berjalan.
- **Kartu status tidak lagi hijau saat perlindungan belum aktif** — `primaryContainer`
  hanya dipakai bila `protected`; keadaan lain memakai `surfaceContainerHigh`. Kartu
  hijau bertuliskan "HP anak belum terhubung" tetap terbaca "aman" dari sekilas
  pandang, berlawanan dengan teksnya.
- **Beranda menyegarkan status perangkat saat layar kembali aktif** — sebelumnya
  status hanya dimuat sekali saat ViewModel dibuat, sehingga orang tua yang baru
  mempairing HP anak tetap melihat "HP anak belum terhubung" sampai aplikasi dibuka
  ulang. Pemuatan ulang tidak mengembalikan daftar ke spinner agar tidak berkedip.
- **Batas waktu bermain di HP anak diberi label "bawaan aplikasi"** — batas harian
  belum bisa diatur orang tua (Fase 3), jadi menampilkan "1 jam tersisa" tanpa
  keterangan membuat anak dan orang tua mengira itu keputusan orang tua. Sapaan di
  launcher juga tidak lagi menyiratkan "waktu bermainmu dibuat oleh orang tua" bila
  batasnya masih bawaan.

### Fixed
- **Kode pairing menampilkan "37907474 menit"** — `expires_at` yang jauh di masa depan
  dirender sebagai menit mentah. Sisa waktu di atas satu jam kini memakai satuan jam.
- **Layar masuk memantul kembali ke Beranda setelah "Keluar"** — `SignInViewModel`
  hidup selama Activity, jadi state `signedIn` masih `true` dari sesi sebelumnya dan
  `LaunchedEffect(state.signedIn)` langsung memindahkan pengguna kembali. Perpindahan
  layar kini hanya dipicu hasil `submit` yang berhasil. Pola yang sama diperbaiki di
  layar pairing HP anak.
- **Pesan "periksa email" dan catatan hasil aksi hilang sebelum terbaca** —
  `LaunchedEffect` memanggil `onNoticeShown()` tanpa jeda sehingga pesan terhapus
  pada frame berikutnya. Pesan masuk kini bertahan sampai pengguna mengubah isian,
  dan catatan di Beranda tampil 4 detik.
- **Hitung mundur kode pairing lama menimpa kode baru** — dua coroutine berjalan
  bersamaan dan yang lama menulis `secondsLeft` milik kode lama, membuat kode baru
  tampak langsung kedaluwarsa. Job lama kini dibatalkan.
- **"Keluar" berpindah layar sebelum sesi terhapus** — `signOut()` meluncurkan
  coroutine tanpa ditunggu, sehingga `MainActivity` sempat membaca sesi yang masih
  ada. Sekarang `suspend` dan ditunggu sebelum berpindah.
- **Profil usia `sd_akhir` membuka SEMUA aplikasi** — `PolicyEngine` mengembalikan
  ALLOW untuk aplikasi tanpa aturan bila profil `SD_AKHIR`, sehingga HP anak
  menampilkan Chrome, Play Store, dan Settings meski orang tua hanya mengizinkan
  dua aplikasi. Bertentangan dengan ADR-002 ("default allowlist: semua terblokir").
  Default kini **selalu BLOCK** untuk kedua profil. Ditemukan lewat verifikasi
  emulator, bukan lewat test — test lama justru mengunci perilaku yang salah.
- **`child_id` perangkat diurai dari JWT** — token yang bukan JWT (mis. token uji)
  membuat perangkat dianggap belum pairing. `child_id` kini disimpan eksplisit saat
  pairing, tidak bergantung pada bentuk token.

- **Tab Aplikasi orang tua** (`app-parent`) — tempat orang tua mengubah allowlist yang
  dipakai launcher anak (ADR-002):
  - `AppsViewModel` + `AppsScreen`: permintaan izin dari anak (bisa diputuskan di sini
    juga, bukan hanya di Beranda) dan sakelar izin/blokir per aplikasi.
  - Perubahan **optimistis** dengan pengembalian bila server menolak — sakelar tidak
    pernah menampilkan aturan yang sebenarnya tidak tersimpan.
  - Status `limited` ditampilkan sebagai **"Dibatasi waktu (belum dapat diatur)"**:
    keterbatasan dinyatakan, tidak disembunyikan.
- **`core-data`**:
  - `AppRulesRepository` + `AppRuleStatus` (pemetaan `allowed`/`blocked`/`limited`/
    `pending`), `displayName()`, dan kontrak `GET /policy` + `PUT /policy/app-rules`.
  - **`SessionStore`** — token sesi disimpan **terenkripsi**
    (`EncryptedSharedPreferences` + Android Keystore), terpisah dari `ProfileStore`
    yang hanya berisi nama & ID anak (`SECURITY-PRIVACY.md` §T9).
- **`core-ui`**: `AppRuleRow` (sakelar + keterangan) dan `SectionNote`.
- **`supabase/functions/policy-app-rules`** — Edge Function `PUT /policy/app-rules`:
  menerima **sebagian** aturan, validasi menyeluruh sebelum menyimpan, menaikkan
  `policy_version` agar perangkat anak menarik aturan baru.
- `API.md` §2 — kontrak `PUT /policy/app-rules` + tabel otorisasi.
- `AppNameFormat` dipindah dari `core-ui` ke `core-policy` agar `core-data` dapat
  memakainya tanpa menarik dependensi Compose.
- **13 unit test baru** (pemetaan status 7, pembaruan daftar 6) + **4 test
  instrumentasi** `EncryptedSessionStore`.

- **Empat endpoint layar orang tua tidak punya Edge Function** — `GET /policy` hanya
  menerima sesi perangkat, padahal tab Aplikasi memanggilnya dengan sesi orang tua +
  `child_id`; di Supabase nyata itu selalu `401`. `GET /access-requests`,
  `POST /access-requests/{id}/decision`, dan `GET /reports/daily` bahkan belum ada
  implementasinya. Keempatnya ditambahkan, termasuk pemeriksaan kepemilikan anak
  (service role melewati RLS) dan kunci optimistis `status = 'pending'` agar dua
  orang tua tidak saling menimpa keputusan. Tab Aplikasi sebelumnya hanya tampak
  berfungsi karena diuji dengan server tiruan.
- **"Minta tambahan waktu" dikirim sebagai aplikasi** — launcher anak mengirim
  `target_type = "app"` dengan target `"waktu-bermain"`. Bila disetujui, server
  menulis baris `app_rules` berisi `waktu-bermain`: entri yang tidak pernah cocok
  dengan paket mana pun. Ditambahkan `target_type = "time"`
  (`0005_target_type_time.sql`), dan server hanya menulis `app_rules` untuk target
  `app`. Tab Aplikasi kini menyaring permintaan dengan `appRequests()` (tidak peka
  huruf besar/kecil) sehingga permintaan domain/waktu tidak tampil sebagai aturan
  aplikasi.
- **Token sesi tersimpan tetapi tidak pernah dikirim** — `OkHttpClient` tidak punya
  interceptor otorisasi, jadi semua endpoint yang butuh sesi orang tua akan menjawab
  `401` meski pengguna sudah masuk. Ditambahkan `AuthInterceptor` yang mengirim
  `Authorization: Bearer <token>` dan membaca token **saat permintaan dikirim**
  (bukan saat klien dibuat), dengan 5 unit test memakai `MockWebServer` untuk
  memastikan header benar-benar sampai ke kabel.
- **Permintaan izin domain tampil sebagai "Com"** — nama target diproses dengan
  `AppNameFormat` (untuk nama paket), sehingga `contoh.com` menjadi "Com" dan
  `belajar.kemdikbud.go.id` menjadi "Id". Orang tua lalu menyetujui situs yang tidak
  bisa ia kenali. Ditambahkan `AppTargetFormat` yang membedakan aplikasi dan domain
  (domain ditampilkan apa adanya, tanpa skema/`www`), dipakai Beranda **dan** tab
  Aplikasi. 5 unit test menjaga perilakunya.
- **Klaim berlebihan di tab Aplikasi** — teks penutup berbunyi "perubahan berlaku di
  HP anak", padahal launcher anak belum menarik `/policy` (pairing perangkat belum
  dibangun) dan masih memakai `STARTER_ALLOWLIST` lokal. Teks diganti agar
  menyatakan batas kemampuan yang sebenarnya; `LauncherFilter` diberi catatan yang
  sama. Larangan L8 berlaku untuk klaim, bukan hanya data.
- **"Anda belum masuk" padahal token baru disimpan** — `EncryptedSharedPreferences`
  ditulis dengan `apply()` (asinkron), sehingga token kadang belum tertulis saat
  dibaca dan pengguna diminta masuk ulang. Diganti `commit()`. Ditemukan lewat
  verifikasi di emulator; `GET /policy` tidak pernah terkirim sama sekali.
- **`core-data` bergantung pada modul Compose** untuk `AppNameFormat` — dipindah ke
  `core-policy` (Kotlin murni).
- Teks penutup tab Aplikasi terpotong di tepi bawah — diberi jarak.
- **`automasi/jalankan.sh`** — build + pasang + buka aplikasi tanpa Android Studio
  (`build` / `emulator` / `anak` / `orangtua` / `keduanya`). Memakai `adb` yang sama
  bila perangkat fisik tersambung, dan menyalakan emulator dengan `-no-snapshot`
  (tanpa ini emulator sering gagal boot). `README.md` & `AUTOMASI.md` diperbarui:
  Android Studio **tidak wajib** — JDK 17 + Android SDK cukup.
- **Komponen bersama Material 3 di `core-ui`** (Fase 1, langkah pertama):
  - `PenjagaColors`/`statusColors` (`PenjagaColors.kt`) — warna status success/warning/locked di luar peran inti M3.
  - `Type.kt` (`PenjagaTypography`) dan `Shape.kt` (`PenjagaShapes`, `PillShape`, `CardShape`, `Space`) sesuai `DESIGN.md` §2–3.
  - `Surfaces.kt` — `PenjagaCard`, `StatusBanner` (INFO/SUCCESS/WARNING/LOCKED), `EmptyState` (keadaan kosong yang jujur, Larangan L8), `statusColor`.
  - `NavBar.kt` — `PenjagaNavBar` + `NavDestination`: item aktif ditandai pill + label tebal (bukan warna saja), tinggi ≥ 48 dp, menghormati `navigationBars` inset.
  - `Buttons.kt` — `PenjagaPrimaryButton`, `PenjagaSecondaryButton`, `PenjagaOutlinedButton`, `PenjagaTextButton`, `PenjagaChip`, `SettingSwitchRow`.
  - `Progress.kt` — `PenjagaProgressBar` (dengan `progressBarRangeInfo`/`stateDescription`), `MetricItem`.
  - `gallery/ComponentGallery.kt` — galeri `@Preview` untuk memeriksa semua komponen di tema cerah & gelap (alat pengembangan, data contoh tidak pernah tampil di aplikasi nyata).
- **`app-parent`** kini memakai `Scaffold(bottomBar = PenjagaNavBar)` + `ComponentGallery` sebagai kerangka Fase 1.
- `ColorContrastTest` bertambah 1 test (4 total) yang menjaga pasangan warna **komponen** (chip, banner, nav bar, kartu) lolos WCAG AA di kedua tema.
- **Launcher anak** (`app-child`) — implementasi `desain/ui/anak-launcher.png`:
  - Grid ikon aplikasi dengan **ikon asli** dari `PackageManager`, tiga kolom.
  - Penyaringan memakai `PolicyEngine` yang sama dengan penegakan aturan
    (`LauncherFilter`) — launcher dan blokir tidak boleh berbeda pendapat (ADR-002).
    Default **menutup semua** kecuali `STARTER_ALLOWLIST` yang eksplisit, karena
    onboarding pengisi allowlist belum dibangun.
  - `LauncherViewModel` + `LauncherScreen`: sapaan anak, tanggal berbahasa Indonesia,
    progres pemakaian, kartu "Sisa waktu bermain" (FR-07), dan pesan penjelasan.
  - Tombol "Minta tambahan waktu" mengirim **`POST /access-requests` sungguhan**
    (`ChildRequestRepository`); setiap hasil punya pesan sendiri — terkirim, belum
    terhubung, tidak ada internet, gagal. Tidak ada kegagalan diam-diam.
- **`core-data` — pencatat pemakaian lokal** (`UsageTracker`/`RoomUsageTracker`):
  - Tabel Room `daily_usage` (kunci `day` + `packageName`), versi DB 1 → 2.
  - `UsageMath` (murni, teruji): selisih waktu nyata antar laporan, bukan asumsi
    per detik; jam mundur tidak menghasilkan angka negatif; sesi > 30 menit dibatasi
    agar perangkat yang mati semalaman tidak meledakkan angka.
- **`core-ui`**: `AppTile`, `AppIconGrid`, `RemainingTimeCard`, `AppIconImage`.
- `ChildApi.requestAccess` + DTO `AccessRequestCreate`/`AccessRequestCreated` sesuai
  `API.md` §6.
- Izin `QUERY_ALL_PACKAGES` di manifest `app-child` (hanya untuk membangun launcher;
  daftar aplikasi tidak pernah dikirim ke server) + justifikasi Play yang dicatat.
- **19 unit test baru** di `app-child`: penyaringan allowlist (6), keadaan sisa waktu (4),
  pesan status permintaan izin (6) — termasuk penjaga agar pesan tidak membocorkan
  istilah teknis ke anak. **3 test instrumentasi** `UsageTracker` di perangkat sungguhan.
- **Layar Beranda orang tua** (`app-parent`) — implementasi nyata pertama dari desain
  `desain/ui/orangtua-beranda.png`:
  - `HomeViewModel` (MVVM) dengan state bertipe `Section` — membedakan **memuat**,
    **berhasil** (`data = null` berarti "belum ada data"), dan **gagal**.
  - `HomeScreen` — sapaan, kartu status perlindungan, permintaan izin (FR-07), aktivitas hari ini.
  - Komponen baru di `core-ui`: `ProtectionStatusCard`, `PermissionRequestRow`,
    `UsageRow`, `AppAvatar`.
  - Tab **Beranda** sudah layar sungguhan; tab Aplikasi/Jadwal/Lainnya menampilkan
    "belum tersedia" (bukan data contoh).
- **`core-data`**:
  - Kontrak `GET /reports/daily` (`DailyReportResponse`, `DailyReportDay`, `PackageUsage`) sesuai `API.md` §5.
  - `ProfileStore` berbasis **DataStore** (nama panggilan, `child_id`, nama anak) + `ParentProfile`.
  - `HomeRepository` (+ `DefaultHomeRepository`) dan `LoadResult` — galat jaringan
    dipisahkan dari "belum ada data"; pesan galat tidak membocorkan detail teknis.
  - `NetworkModule` — Retrofit + kotlinx-serialization + OkHttp; base URL dari
    `BuildConfig.API_BASE_URL`; logging HTTP hanya di debug dan tanpa body.
- `network_security_config` — rilis wajib HTTPS; debug mengizinkan HTTP hanya ke host uji lokal.
- Utilitas + test: `DurationFormat` ("1j 40m", "52 menit"), `AppNameFormat`
  (`com.instagram.android` → "Instagram"). Test instrumentasi `ProfileStore`.
- `API.md` §0 — cara mengatur base URL & aturan keamanan jaringan per build.

- **Launcher menampilkan "1 jam" sebagai batas sementara** — nilai ini bawaan, bukan
  kebijakan orang tua; dicatat di kode dan `LauncherUiState.DEFAULT_DAILY_LIMIT_MS`
  sampai sinkronisasi kebijakan (Fase 3) tersedia.
- Ikon aplikasi tampak tenggelam di kotaknya (48 dp tetap) — kini mengisi kotak
  dengan padding proporsional.
- **Kartu status Beranda menyala di tema gelap** — memakai `primary` (#8FD6B0 di tema
  gelap). Diganti `primaryContainer`/`onPrimaryContainer`; desain gelap memang hijau gelap.
- **`HomeViewModel` tidak pernah memuat aktivitas** — `child_id` tidak tersimpan di state
  sehingga `loadActivity` selalu melihat `null`. Diperbaiki + dimuat ulang saat profil berubah.
- **Nama aplikasi menyesatkan**: `com.mojang.minecraftpe` tampil "Minecraftpe",
  `com.instagram.android` tampil "Android" (terbaca seperti sistem operasi).
  Ditangkap test `AppNameFormatTest` setelah dua percobaan perbaikan yang masih salah.
- `MainActivity` crash saat galeri dibungkus `verticalScroll` (lihat riwayat di bawah).

- `MainActivity` crash saat galeri dibungkus `verticalScroll` (lihat riwayat di bawah).

- **Bug crash**: `MainActivity` orang tua membungkus galeri (sudah `verticalScroll`) dengan `Column(verticalScroll)` → `IllegalStateException` batasan tinggi tak terhingga. Scroll luar dihapus.
- **Label nav bar terpotong** garis navigasi sistem → `windowInsetsPadding(WindowInsets.navigationBars)` di `PenjagaNavBar`.
- **Chip "1 baru" sulit dibaca di tema gelap** (latar `errorContainer` #93000A pada teks 12 sp) → memakai `error`/`onError`, konsisten dengan tema cerah.
- `automasi/check.sh`: detector impeccable tidak lagi memindai `graphify-out/`, `*/build/`, `node_modules/` (sebelumnya memberi peringatan kontras palsu dari artefak alat).
- Dokumen perencanaan lengkap:
  - `RANCANGAN.md` (v2.0, sumber kebenaran desain)
  - `PRD.md`, `AGENTS.md`, `API.md`, `DATABASE.md`
  - `SECURITY-PRIVACY.md`, `TESTING.md`, `WORKFLOW.md`, `ROADMAP.md`
  - `ADR/` (catatan keputusan arsitektur 001–008)
- **Scaffold Fase 0 (kode nyata, siap dikembangkan):**
  - **Gradle multi-modul**: `app-child`, `app-parent`, `core-policy`, `core-data`, `core-ui`; version catalog `gradle/libs.versions.toml`; Gradle wrapper 8.11.1.
  - **`core-policy`** — `PolicyEngine` (urutan evaluasi 1–9) + `ReasonCode`; **21 unit test**, cakupan instruksi **92%** (Jacoco).
  - **`core-data`** — Room (`PolicySnapshotEntity`, `EventQueueEntity`, DAO, DB), DTO & kontrak `ChildApi`/`ParentApi`, `EventRepository`, modul Hilt; skema Room diekspor.
  - **`core-ui`** — tema Material 3 (`PenjagaTheme`) + `BlockScreen`.
  - **`app-child` & `app-parent`** — `@HiltAndroidApp`, `MainActivity` Compose, manifest, ikon adaptif, tema. Kedua APK debug terbangun.
  - **`supabase/`** — 4 migrasi (skema + partisi, RLS lengkap, trigger versi & audit, cron), `seed.sql`, `config.toml`, 5 Edge Function (pair-create, pair-redeem, policy, events-batch, heartbeat) + shared cors/auth.
  - **Automasi** — `automasi/env.sh` (deteksi JDK 17 & Android SDK), cakupan ≥ 90% di `check.sh` & CI, job backend Supabase di CI.
  - **Dokumentasi** — `STRUKTUR.md` (peta proyek), `.env.example`, `local.properties.example`.

- Parser TOML version catalog (komentar `//` → `#`).
- `supabase/config.toml` (hapus `inbucket`/`storage` yang usang, `auth.email.enabled`).
- Lint SQL menjadi *skip* (bukan gagal) bila Supabase lokal tidak berjalan.

### Notes
- **Fase 0 selesai.** Verifikasi lokal: `./gradlew test` (21 lulus), `lint` bersih, kedua APK terbangun, migrasi + RLS diuji di Postgres (isolasi antar-keluarga & antar-perangkat terbukti), `automasi/check.sh` **LULUS**.
- **Fase 1 dimulai:** komponen bersama **dan layar Beranda orang tua** selesai,
  **diverifikasi visual di emulator** (API 37, tema cerah & gelap) dengan:
  - keadaan kosong/galat nyata (server belum dideploy),
  - keadaan berisi data memakai server uji lokal (`/access-requests`, `/reports/daily`),
  - alur keputusan izin teruji (POST `…/decision` → item hilang, angka turun).
- Tab Aplikasi/Jadwal/Lainnya masih placeholder "belum tersedia". Angka yang belum ada
  sumbernya ditampilkan sebagai `—` atau `EmptyState`, tidak pernah dikarang (L8).
- Belum ada fitur produk (pencatatan aktivitas, VPN, dll.) — itu Fase 1+ (lihat `ROADMAP.md`).

### Tooling
- Memasang 5 agent skill (lihat `TOOLING.md`), dengan commit dipin di `skills-lock.json`:
  - `security-audit` (cloudflare/security-audit-skill) — `.agents/skills/security-audit/`
  - `hallmark` (Nutlope/hallmark) — `.agents/skills/hallmark/`
  - `graphify` (Graphify-Labs/graphify) — `.agents/skills/graphify/`
  - `impeccable` (pbakaus/impeccable) — `.claude/skills/`, `.opencode/skills/`
  - `ECC` (affaan-m/ECC, profil minimal) — `~/.config/opencode/`
- Menambahkan `.gitignore` (secret, build, output skill) dan `TOOLING.md`.
- `PRODUCT.md` dibuat via `/impeccable init` (Platform: android; pengguna pilot = keluarga sendiri; merek prioritas Xiaomi/Oppo/Vivo/Samsung; batasan: gratis, bahasa Indonesia, tanpa pelacak).
- `uv` + `graphify` CLI terpasang; `.graphifyignore` disiapkan (graf kode dibangun setelah modul Kotlin ada).

### Automation
- `bash automasi/setup.sh` — setup sekali: prasyarat, git hooks, config impeccable, graphify, verifikasi skill.
- `automasi/check.sh` (+`--full`) — satu perintah verifikasi otomatis.
- Git hooks (`pre-commit`, `pre-push`) via `.githooks/` (core.hooksPath).
- GitHub Actions: `ci.yml` (docs guard + android + design-detector + graph), `release.yml` (APK), `maintenance.yml` (keep-alive + backup).
- Dokumentasi: `AUTOMASI.md`.
