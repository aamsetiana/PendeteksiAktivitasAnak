# CHANGELOG

Format mengikuti [Keep a Changelog](https://keepachangelog.com/id/1.1.0/) dan [SemVer](https://semver.org/lang/id/).

## [Unreleased]

### Added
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

### Fixed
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

### Fixed
- Parser TOML version catalog (komentar `//` → `#`).
- `supabase/config.toml` (hapus `inbucket`/`storage` yang usang, `auth.email.enabled`).
- Lint SQL menjadi *skip* (bukan gagal) bila Supabase lokal tidak berjalan.

### Notes
- **Fase 0 selesai.** Verifikasi lokal: `./gradlew test` (21 lulus), `lint` bersih, kedua APK terbangun, migrasi + RLS diuji di Postgres (isolasi antar-keluarga & antar-perangkat terbukti), `automasi/check.sh` **LULUS**.
- **Fase 1 dimulai:** komponen bersama selesai dan **diverifikasi visual di emulator** (API 37, tema cerah & gelap). Layar sungguhan menyusul bertahap — sebelum Fase 2, kartu yang menyajikan angka (waktu layar, jumlah aplikasi) memakai `EmptyState`, bukan angka contoh.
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
