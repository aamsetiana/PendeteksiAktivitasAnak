# AUTOMASI.md — Otomatisasi Proyek "Penjaga Anak"

Dokumen ini menjelaskan bagaimana **kelima agent skill** yang sudah terpasang (`security-audit`, `impeccable`, `hallmark`, `ECC`, `graphify`) **dijalankan otomatis** saat proyek mulai dikembangkan — sehingga Anda tidak perlu mengingat-ingat perintahnya.

> Ringkas: jalankan **`bash automasi/setup.sh` sekali**, lalu automasi berjalan sendiri lewat **git hooks + CI**.

---

## 1. Satu perintah untuk menyiapkan semuanya

```bash
bash automasi/setup.sh
```

Yang dilakukan (idempoten, aman diulang):

| Langkah | Efek |
|---|---|
| Cek prasyarat | git, node, uv; Java diperiksa (tidak wajib saat docs-only) |
| **Git hooks** | pasang `pre-commit` & `pre-push`, set `core.hooksPath=.githooks` |
| **Impeccable** | buat `.impeccable/config.json` → `buildPath: code`, `telemetry: false` |
| **Graphify** | pasang CLI bila belum ada; bangun graf **jika** sudah ada kode |
| **Verifikasi skill** | cek isi `skills-lock.json` ada di disk |

---

## 2. Automasi saat commit & push (git hooks)

### `pre-commit` (cepat, < 10 detik)
- ❌ **Menolak** commit berisi secret/artefak terlarang: `local.properties`, `.env`, `google-services.json`, `*.jks`, `*.keystore`.
- ❌ **Menolak** file > 5MB (cegah repo bengkak).
- ✅ Jika ada perubahan `*.kt` dan Gradle siap → jalankan `ktlintCheck`.

### `pre-push` (verifikasi sebelum naik)
- Menjalankan `automasi/check.sh` (dokumen inti, lint, unit test, dsb.).
- Gagal → push dibatalkan. Bisa dilewati darurat: `git push --no-verify`.

> Hook dipasang di `.githooks/` (bukan `.git/hooks`) agar ikut tersimpan di repo dan dipakai semua kontributor/agen.

---

## 3. `automasi/check.sh` — satu perintah semua pemeriksaan

```bash
automasi/check.sh          # cepat: dokumen, lint, unit test
automasi/check.sh --full   # + design detector, security-audit, build graf
```

| Langkah | Skill/alat | Kapan aktif |
|---|---|---|
| Dokumen inti ada | — | selalu |
| `ktlint` + `lint` + `unit test` | Gradle | bila ada Gradle/**Kotlin** |
| Cakupan `core-policy` | Jacoco | bila task Jacoco ada |
| `supabase db lint` | Supabase CLI | bila ada `supabase/*.sql` |
| Design detector `detect` | **impeccable** | bila ada UI **web** (HTML/JSX); UI Compose → manual |
| Security audit (prompt) | **security-audit** | `--full` |
| Build graf `extract`+`cluster-only` | **graphify** | `--full` + ada kode |

Skrip **tidak gagal** bila modul belum ada (status docs-only) — ini penting agar otomatisasi tidak menghalangi saat proyek baru mulai.

### `automasi/jalankan.sh` — build & jalankan tanpa Android Studio

```bash
automasi/jalankan.sh build        # hanya membangun APK debug
automasi/jalankan.sh emulator     # nyalakan emulator (-no-snapshot) & tunggu boot
automasi/jalankan.sh anak         # build + adb install + buka app-child
automasi/jalankan.sh orangtua     # build + adb install + buka app-parent
automasi/jalankan.sh keduanya     # kedua APK
```

Bukan pemeriksaan mutu (itu tugas `check.sh`), melainkan pembantu pengembangan:
menghapus kebutuhan menghafal urutan `gradlew` → `adb install` → `am start`.
Bila perangkat fisik tersambung, skrip memakai `adb` yang sama.

---

## 4. CI Otomatis (GitHub Actions)

### `.github/workflows/ci.yml` (setiap push/PR)
- **docs-and-ci** — gagal bila dokumen inti hilang atau secret ter-commit.
- **android** — `ktlint` + `lint` + `unit test` + cakupan `core-policy` (otomatis **dilewati** bila belum ada Gradle).
- **design-detector** — `impeccable detect --sarif` bila ada UI web, unggah ke Code Scanning.
- **graph** — `graphify extract`/`cluster-only`, unggah `GRAPH_REPORT.md` sebagai artefak (bila ada kode).

### `.github/workflows/release.yml` (tag `v*`)
- Build APK release (child + parent), unggah ke **GitHub Release**.
- Signing via secret `KEYSTORE_BASE64` (opsional).

### `.github/workflows/maintenance.yml` (terjadwal)
- **Harian**: ping Supabase (keep-alive agar tidak di-pause).
- **Mingguan**: `pg_dump` subset → artefak privat (retensi 30 hari).

**Secret yang perlu diisi di GitHub** (Settings → Secrets):

| Secret | Untuk |
|---|---|
| `KEYSTORE_BASE64`, `KEY_ALIAS`, `KEY_PASSWORD`, `STORE_PASSWORD` | signing APK |
| `SUPABASE_URL`, `SUPABASE_ANON_KEY` | keep-alive |
| `SUPABASE_DB_URL` | backup mingguan |

---

## 5. Kapan tiap skill "hidup"

| Skill | Otomatis lewat | Manual (saat perlu penalaran) |
|---|---|---|
| **security-audit** | `check.sh --full` memberi prompt; CI docs guard mencegah secret | "security audit this codebase" (fokus RLS/token/VPN) |
| **impeccable** | `detect` di CI & `check.sh` (UI web); config code-first + telemetry off | `/impeccable critique\|audit` untuk Compose |
| **hallmark** | tidak dijalankan otomatis (hanya untuk halaman **baru**) | `/hallmark` saat membuat landing page |
| **ECC** | `check.sh` meniru `verification-loop` (lint→test→diff) | `tdd-workflow`, `architecture-decision-records` saat koding |
| **graphify** | pre-push? tidak; CI `graph` job + `check.sh --full` | `/graphify query\|path\|explain` |

> Catatan: hook & CI menjalankan **pengecekan mekanis**. Skill yang butuh penalaran model (audit mendalam, desain) tetap dipicu manual — otomatisasi menyiapkan *pemicu* dan *gerbangnya*.

---

## 6. Alur harian yang disarankan

```bash
# Mulai kerja
git switch -c feat/core-policy

# ...menulis kode + test (gunakan ECC tdd-workflow) ...

# Cek sebelum commit
automasi/check.sh

# Commit (pre-commit berjalan otomatis)
git add -A && git commit -m "feat(policy): PolicyEngine awal"

# Push (pre-push menjalankan check.sh otomatis)
git push
# → CI GitHub menjalankan semua job
```

---

## 7. Struktur yang ditambahkan

```
automasi/
├── setup.sh            # pasang semua automasi (sekali)
├── check.sh            # satu perintah verifikasi (cepat / --full)
└── hooks/
    ├── pre-commit      # cegah secret & file besar
    └── pre-push        # jalankan check.sh
.github/workflows/
├── ci.yml              # docs guard + android + design-detector + graph
├── release.yml         # build & rilis APK
└── maintenance.yml     # keep-alive Supabase + backup mingguan
.impeccable/config.json # code-first, telemetry off
.graphifyignore         # abaikan tooling pihak ketiga saat membangun graf
```

---

## 8. Hal yang perlu diperhatikan

1. **Java/JDK**: build Android butuh JDK 17 (Android Studio menyediakannya). Saat masih docs-only, tidak wajib.
2. **Graphify** hanya membangun graf bila sudah ada file `*.kt`/`*.sql`; untuk dokumen butuh backend LLM (`--backend ollama` untuk lokal).
3. **Design detector** hanya untuk UI web; UI Compose diaudit manual dengan §Android di `impeccable`.
4. **Aktifkan hook di mesin lain** cukup `bash automasi/setup.sh` (atau `git config core.hooksPath .githooks`).
5. **Jangan** menonaktifkan `pre-commit` untuk melewati larangan secret — perbaiki penyebabnya.
