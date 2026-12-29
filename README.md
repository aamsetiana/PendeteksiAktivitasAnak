# Penjaga Anak

Aplikasi kontrol orang tua untuk anak Sekolah Dasar (Android).
Dua aplikasi + satu backend, dibangun dengan Kotlin + Jetpack Compose dan Supabase — **biaya nol**.

> **Philosophy:** aturan rumah digital yang transparan — bukan aplikasi mata-mata.
> Anak tahu HP-nya dijaga; orang tua tetap punya kendali; privasi anak dihormati.

---

## Apa saja isinya?

| Aplikasi | Dipasang di | Fungsi |
|---|---|---|
| **Child Agent** | HP anak | Menegakkan aturan, mencatat aktivitas, melindungi diri dari dihapus |
| **Parent App** | HP orang tua | Atur aturan, lihat aktivitas, setujui izin, terima peringatan |
| **Backend** | Supabase + FCM | Akun, sinkron aturan, log, push |

**Fitur inti:** allowlist default, blokir/batasi aplikasi, jadwal & batas waktu, permintaan izin, filter web DNS, anti-hapus, deteksi tamper, Kid Launcher.

---

## Prasyarat

**Android Studio tidak wajib.** Cukup terminal + JDK 17 + Android SDK
(command-line tools, `platform-tools`, `emulator`). Android Studio hanya
memudahkan urusan GUI; seluruh build, test, dan pemasangan bisa lewat `adb`.

- JDK 17 (`brew install --cask temurin@17` di macOS)
- Android SDK: `platform-tools` (adb) + `emulator` + satu system image
- Akun Supabase (tier gratis) & Firebase (FCM)
- Perangkat/emulator Android 8.0+ (minSdk 26)
- Untuk Device Owner: HP baru/reset + kabel (uji via `adb`)

---

## Mulai cepat

Prasyarat: **JDK 17** dan Android SDK. Automasi mendeteksi keduanya otomatis
(`automasi/env.sh`), jadi `./gradlew` langsung jalan.

```bash
# 1. Clone & siapkan automasi (sekali)
git clone <repo-url> && cd PendeteksiAktivitasAnak
bash automasi/setup.sh

# 2. Konfigurasi SDK (hanya bila tidak terdeteksi otomatis)
cp local.properties.example local.properties   # sdk.dir=... (jangan commit)

# 3. Build kedua aplikasi
./gradlew :app-child:assembleDebug :app-parent:assembleDebug

# 4. Uji logika inti (PolicyEngine) + cakupan ≥ 90%
./gradlew :core-policy:test :core-policy:jacocoTestReport

# 5. Semua pemeriksaan sekaligus
automasi/check.sh          # cepat: dokumen, lint, unit test, cakupan
automasi/check.sh --full   # + design detector, security-audit prompt, graf
```

### Menjalankan aplikasi tanpa Android Studio

```bash
bash automasi/jalankan.sh emulator        # nyalakan emulator & tunggu boot
bash automasi/jalankan.sh anak            # build + pasang + buka aplikasi anak
bash automasi/jalankan.sh orangtua        # build + pasang + buka aplikasi orang tua
bash automasi/jalankan.sh keduanya        # keduanya sekaligus
bash automasi/jalankan.sh build           # hanya membangun APK
```

APK ada di `app-child/build/outputs/apk/debug/` dan
`app-parent/build/outputs/apk/debug/`. Bisa juga dipasang manual:

```bash
adb install -r app-child/build/outputs/apk/debug/app-child-debug.apk
```

**Tanpa emulator, ke HP sungguhan:** nyalakan *Opsi pengembang → USB debugging*,
sambungkan kabel, lalu `adb devices` (izinkan di HP) dan jalankan perintah
`anak`/`orangtua` di atas — skrip memakai `adb` yang sama.

> Catatan emulator: pakai `-no-snapshot` (sudah dipakai skrip). Tanpanya emulator
> sering gagal boot. Emulator yang baru menyala kadang memunculkan dialog
> *"System UI isn't responding"* — itu masalah emulator, bukan aplikasi; tekan
> **Wait**.

### Backend (Supabase)

```bash
# Butuh Docker + Supabase CLI
supabase start                 # jalankan stack lokal
supabase db reset              # terapkan 4 migrasi + seed.sql
supabase db lint --local       # lint skema & RLS
supabase functions serve       # jalankan Edge Functions lokal
```

> **Struktur modul:** `app-child`, `app-parent`, `core-policy`, `core-data`,
> `core-ui`, `supabase/` — lihat `RANCANGAN.md` §6. Detail automasi: `AUTOMASI.md`.

---

## Dokumentasi

| Dokumen | Isi |
|---|---|
| [RANCANGAN.md](RANCANGAN.md) | **Sumber kebenaran desain** — arsitektur, komponen, backend, risiko |
| [PRD.md](PRD.md) | Kebutuhan produk, FR & NFR, alur, prioritas |
| [AGENTS.md](AGENTS.md) | Panduan kontributor & agen AI, aturan kerja, larangan |
| [API.md](API.md) | Kontrak endpoint & pesan push |
| [DATABASE.md](DATABASE.md) | Skema, RLS, trigger, cron |
| [SECURITY-PRIVACY.md](SECURITY-PRIVACY.md) | Keamanan, privasi, UU PDP |
| [docs/kebijakan-privasi.md](docs/kebijakan-privasi.md) | Teks publik Kebijakan Privasi v1 (juga tersedia sebagai HTML statis di `docs/kebijakan-privasi.html`) |
| [TESTING.md](TESTING.md) | Rencana uji & QA |
| [WORKFLOW.md](WORKFLOW.md) | Alur git, PR, rilis |
| [KOLABORASI.md](KOLABORASI.md) | Pembagian kerja 2 orang, kepemilikan file, gerbang konfirmasi |
| [ROADMAP.md](ROADMAP.md) | Peta jalan & milestone |
| [CHANGELOG.md](CHANGELOG.md) | Riwayat perubahan |
| [TOOLING.md](TOOLING.md) | Agent skills terpasang (security-audit, impeccable, hallmark, ECC, graphify) |
| [AUTOMASI.md](AUTOMASI.md) | Cara otomatisasi skill berjalan (git hooks, `check.sh`, CI, release, backup) |
| [STRUKTUR.md](STRUKTUR.md) | Peta direktori proyek & alur data inti |
| [ADR/](ADR/) | Catatan keputusan arsitektur |

---

## Prinsip

1. **Default allowlist** — semua terkunci, orang tua membuka yang boleh.
2. **Enforcement lokal** — tetap jalan saat offline.
3. **Transparan** — tidak menyembunyikan aplikasi dari anak.
4. **Data minimal** — tanpa isi pesan/layar.
5. **Fail-safe** — gagal → terkunci/tandai, bukan terbuka.

---

## Status Proyek

🚧 **Fase 0 selesai — fondasi siap dikembangkan.** Struktur Gradle multi-modul,
`PolicyEngine` (21 test, 92% cakupan), skema Supabase + RLS teruji, Edge Functions
inti, dan automasi CI. Lihat [ROADMAP.md](ROADMAP.md) untuk langkah berikutnya (Fase 1:
pencatatan aktivitas & aturan aplikasi).

**Sudah terverifikasi secara lokal:**
- `./gradlew test` → 21 test lulus; cakupan instruksi `core-policy` **92%**.
- `./gradlew lint` → bersih; kedua APK debug dibangun.
- Migrasi Supabase + RLS diuji di Postgres: isolasi antar-keluarga & antar-perangkat terbukti menolak akses lintas pemilik.
- `automasi/check.sh` → **LULUS**.

---

## Lisensi & Catatan

Proyek pribadi/keluarga. Distribusi awal via APK. Google Play (opsional) memerlukan biaya pendaftaran satu kali US$25.

**Bukan stalkerware.** Dengan menggunakan proyek ini, Anda setuju untuk memberi tahu anak bahwa HP-nya dilindungi dan tidak menggunakan alat ini untuk menyadap isi komunikasi.
