# STRUKTUR.md — Peta Proyek

Panduan cepat "file apa di mana" untuk proyek Penjaga Anak. Untuk alasan desain
lihat `RANCANGAN.md`; untuk aturan kontribusi lihat `AGENTS.md`.

---

## 1. Pohon Direktori

```
PendeteksiAktivitasAnak/
├── app-child/                  # Aplikasi HP anak (Child Agent)
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── kotlin/id/penjagaanak/child/
│       │   ├── PenjagaChildApp.kt   # @HiltAndroidApp
│       │   ├── MainActivity.kt      # pairing (bila belum) → launcher
│       │   ├── pairing/             # ★ layar pairing HP anak
│       │   │   ├── ChildPairingViewModel.kt
│       │   │   └── ChildPairingScreen.kt  # 6 angka → pair-redeem
│       │   └── launcher/            # ★ launcher anak
│       │       ├── LauncherFilter.kt    # saringan allowlist via PolicyEngine
│       │       ├── InstalledAppsReader.kt # PackageManager → daftar aplikasi
│       │       ├── LauncherViewModel.kt # state + minta tambahan waktu
│       │       ├── LauncherScreen.kt
│       │       └── LauncherModule.kt    # Hilt
│       └── res/                     # ikon adaptif, tema, string
├── app-parent/                 # Aplikasi orang tua (Parent App)
│   └── src/main/kotlin/id/penjagaanak/parent/
│       ├── MainActivity.kt      # layar masuk → Scaffold + nav bar
│       ├── auth/                # ★ layar masuk & daftar
│       │   ├── SignInViewModel.kt   # masuk/daftar + catat persetujuan privasi
│       │   └── SignInScreen.kt      # syarat persetujuan privasi (FR-01 AC3)
│       ├── pairing/             # ★ "Hubungkan HP anak"
│       │   ├── PairingViewModel.kt  # kode + hitung mundur
│       │   └── PairingScreen.kt     # kode 6 digit, salin, keluar
│       ├── lainnya/             # ★ tab Lainnya (daftar tujuan yang berfungsi)
│       │   └── MoreScreen.kt        # Perangkat anak, Privasi, Data anak
│       ├── privasi/             # ★ layar "Privasi & persetujuan"
│       │   ├── PrivacyViewModel.kt  # status versi + riwayat persetujuan
│       │   ├── PrivacyScreen.kt     # riwayat (versi + tanggal utuh) + tautan teks lengkap
│       │   └── PrivacyPolicyScreen.kt # pembaca teks Kebijakan Privasi lengkap
│       ├── dataanak/            # ★ layar "Data anak" (FR-15)
│       │   ├── ChildDataViewModel.kt # ekspor + hapus permanen
│       │   └── ChildDataScreen.kt    # SAF CreateDocument + dialog hapus
│       ├── home/                # ★ layar Beranda
│       │   ├── HomeViewModel.kt # Section (memuat/berhasil/gagal)
│       │   └── HomeScreen.kt
│       ├── jadwal/              # ★ tab Jadwal (batas total + jadwal)
│       │   ├── ScheduleViewModel.kt
│       │   └── ScheduleScreen.kt
│       └── apps/                # ★ tab Aplikasi (allowlist)
│           ├── AppsViewModel.kt # perubahan optimistis + pengembalian
│           └── AppsScreen.kt
├── core-policy/                # ★ INTI: PolicyEngine (Kotlin murni, JVM)
│   ├── src/main/kotlin/id/penjagaanak/core/policy/
│   │   ├── Decision.kt           # TargetType, Decision, ReasonCode
│   │   ├── format/AppNameFormat.kt   # nama paket → label
│   │   ├── format/AppTargetFormat.kt # aplikasi vs domain (jangan tertukar)
│   │   ├── Models.kt             # Schedule, PolicyRules, PolicyInput/Result
│   │   └── PolicyEngine.kt       # urutan evaluasi 1–9
│   └── src/test/kotlin/…/PolicyEngineTest.kt   # 21 test, cakupan 92%
├── core-data/                  # Room + Retrofit + DTO + repository
│   └── src/main/kotlin/id/penjagaanak/core/data/
│       ├── local/               # Entity, DAO, PenjagaDatabase,
│       │                        # ProfileStore, SessionStore (token orang tua),
│       │                        # DeviceSessionStore (token perangkat anak)
│       ├── remote/              # Dto.kt, Api.kt (kontrak API.md)
│       ├── auth/                # ★ AuthSession, SupabaseAuthApi, AuthRepository
│       │                        # (masuk/daftar/refresh token)
│       ├── consent/             # ★ PrivacyConsentRepository + PrivacyPolicy.VERSION
│       │                        #   + PrivacyPolicyDocument (teks Kebijakan Privasi v1)
│       ├── privacy/             # ★ ChildDataRepository + ExportFileName
│       │                        # (FR-15, ekspor + hapus permanen data anak)
│       ├── pairing/             # ★ ParentPairingRepository (profil anak + kode),
│       │                        # ChildPairingRepository (tukar kode → token)
│       ├── home/                # HomeRepository, ChildRequestRepository
│       ├── apps/                # AppRulesRepository + AppRuleStatus
│       ├── policy/              # ChildPolicyRepository, PolicyMapper,
│       │                        # PolicySnapshotCodec (aturan untuk HP anak)
│       ├── usage/               # UsageTracker + UsageMath (pemakaian harian)
│       ├── repository/          # EventRepository
│       └── di/                  # DatabaseModule, RepositoryModule, NetworkModule,
│                                # AuthNetworkModule (klien auth terpisah)
├── core-ui/                    # Tema Material 3 + komponen bersama
│   └── src/main/kotlin/id/penjagaanak/core/ui/
│       ├── theme/               # Theme.kt, Color.kt, Type.kt, Shape.kt
│       ├── format/              # DurationFormat, LastSeenFormat,
│       │                        # ConsentDateFormat (tanggal persetujuan)
│       ├── component/           # Surfaces, NavBar, Buttons, Progress, Inputs,
│       │                        # HomeComponents, LauncherComponents,
│       │                        # AppRuleComponents, BlockScreen
│       └── gallery/             # ComponentGallery (@Preview, alat dev)
├── supabase/                   # Backend (diterapkan via Supabase CLI)
│   ├── config.toml
│   ├── seed.sql                 # data contoh lokal
│   ├── migrations/
│   │   ├── 0001_init_schema.sql # tabel + partisi
│   │   ├── 0002_rls.sql         # RLS semua tabel
│   │   ├── 0003_triggers.sql    # versi aturan + audit
│   │   ├── 0004_cron_jobs.sql   # job terjadwal (pg_cron)
│   │   ├── 0005_target_type_time.sql  # target_type = "time"
│   │   ├── 0006_usage_local_day.sql # tanggal lokal perangkat pada app_events
│   │   ├── 0007_daily_limit_total.sql # batas total semua aplikasi per hari
│   │   ├── 0008_schedules_enabled.sql # sakelar aktif/nonaktif jadwal
│   │   ├── 0009_retensi_event.sql # prune_events + purge_old_alerts
│   │   ├── 0010_privacy_consent.sql # persetujuan privasi (FR-01 AC2)
│   │   └── 0011_child_data_rights.sql # hapus permanen data anak (FR-15 AC2)
│   └── functions/               # Edge Functions (Deno)
│       ├── _shared/             # cors.ts, auth.ts
│       ├── pair-create/  pair-redeem/
│       ├── children/            # ★ GET/POST profil anak
│       ├── policy/  policy-app-rules/  policy-daily-limit/
│       ├── schedules/           # ★ POST/PUT/DELETE jadwal (FR-08)
│       ├── events-batch/  heartbeat/
│       ├── access-requests/  reports-daily/
│       ├── privacy-consent/     # ★ GET/POST persetujuan privasi
│       └── child-data/          # ★ GET ekspor / DELETE hapus data anak (FR-15)
├── automasi/                   # Otomatisasi lokal
│   ├── setup.sh                 # setup sekali
│   ├── check.sh                 # verifikasi (cepat / --full)
│   ├── env.sh                   # deteksi JAVA_HOME & Android SDK
│   └── hooks/                   # pre-commit, pre-push
├── docs/                       # Dokumen publik
│   ├── kebijakan-privasi.md    # Kebijakan Privasi v1 (langsung terbaca di GitHub)
│   ├── kebijakan-privasi.html  # Versi statis siap GitHub Pages (tanpa CDN/skrip)
│   └── kebijakan-privasi.css   # Gaya bertoken DESIGN.md (Long Document)
├── .github/workflows/          # CI, release, maintenance
├── ADR/                        # catatan keputusan arsitektur (001–008)
├── gradle/libs.versions.toml   # katalog versi terpusat
├── build.gradle.kts, settings.gradle.kts, gradlew*
└── *.md                        # dokumentasi (lihat README indeks)
```

---

## 2. Modul Gradle

| Modul | Plugin | Tujuan |
|---|---|---|
| `core-policy` | Kotlin JVM | Logika keputusan murni — tanpa Android, mudah diuji |
| `core-data` | Android Library | Room, Retrofit, DTO, repository, Hilt module |
| `core-ui` | Android Library | Tema Material 3, komponen Compose bersama |
| `app-child` | Android App | Child Agent (mengonsumsi semua core) |
| `app-parent` | Android App | Parent App |

Ketergantungan: `app-* → core-ui, core-data, core-policy`; `core-data → core-policy`.

---

## 3. Alur Data Inti

```
Aksi pengguna/aturan (Parent App / Supabase)
        │
        ▼
PolicyRules (snapshot) ──room──► core-data ──► Child Agent
        │
        ▼
PolicyInput ──► PolicyEngine.evaluate() ──► PolicyResult(Decision, ReasonCode)
        │
        ▼
Layar blokir / izinkan  (+ EventQueue → dikirim via Edge Function)
```

`PolicyEngine` **murni** (input → output, tanpa efek samping) sehingga aturan bisa
diuji tanpa emulator dan dieksekusi offline di perangkat.

### Alur pairing & sesi

```
HP orang tua                          Server (Supabase)          HP anak
────────────                          ─────────────────          ───────
Masuk (email+sandi)  ──/auth/v1/token──►  access+refresh token
      │                                       │
      ├─ POST /privacy-consent ──────────────►│ privacy_consents (FR-01 AC2)
      │  (gagal → sesi dibatalkan)            │
      └─ SessionStore (terenkripsi)            │
Buat profil anak     ──POST /children────────►  child_id
Buat kode            ──POST /pair/create────►  kode 6 digit (10 menit, sekali pakai)
                                                      │
                        kode dibacakan orang tua ─────┘
                                                      ▼
                                             POST /pair/redeem ──► device_token
                                                      │              + child_id
                                                      └─ DeviceSessionStore
                                                      ▼
                                             GET /policy (aturan orang tua)
```

Dua token itu **terpisah** dan tidak pernah saling menimpa: `SessionStore` untuk
orang tua, `DeviceSessionStore` untuk perangkat anak. `AuthInterceptor` mengirim
token mana pun yang tersedia, sehingga klien API yang sama bisa dipakai kedua app.

---

## 4. Berkas yang Sering Disentuh

| Ingin mengubah… | Edit di |
|---|---|
| Urutan/aturan keputusan | `core-policy/…/PolicyEngine.kt` + test |
| Skema database / RLS | `supabase/migrations/` (buat migrasi baru, jangan ubah yang lama) |
| Kontrak API | `API.md` **lalu** `core-data/…/remote/` & `supabase/functions/` |
| Masuk/daftar orang tua | `core-data/…/auth/` + `app-parent/…/auth/` |
| Persetujuan privasi & teks kebijakan | `core-data/…/consent/` + `supabase/functions/privacy-consent/` + `app-parent/…/privasi/` + `docs/kebijakan-privasi.*` |
| Ekspor & hapus data anak | `core-data/…/privacy/` + `supabase/functions/child-data/` + `app-parent/…/dataanak/` |
| Alur pairing perangkat | `core-data/…/pairing/` + `app-parent/…/pairing/` + `app-child/…/pairing/` |
| Tema / komponen UI bersama | `core-ui/` |
| Versi dependensi | `gradle/libs.versions.toml` |
| Job CI | `.github/workflows/` |

> **Aturan emas:** dokumen (`RANCANGAN.md`, `API.md`, `DATABASE.md`) adalah sumber
> kebenaran. Perubahan kode yang mengubah kontrak **wajib** memperbarui dokumen
> terkait dalam PR yang sama (lihat `AGENTS.md`).
