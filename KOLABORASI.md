# KOLABORASI.md — Pembagian Kerja 2 Orang & Gerbang Konfirmasi

> Rujukan: `WORKFLOW.md` §1–3, `AGENTS.md` §2. Dokumen ini mengikat **dua orang**:
> **Pemilik (Anda)** dan **Kontributor baru**. Bila ada pertentangan, dokumen ini
> menang untuk urusan alur kerja.

---

## 1. Prinsip

1. **Satu perubahan, satu PR, satu persetujuan.** Tidak ada commit yang masuk `main`
   tanpa Anda baca dan setujui lebih dulu.
2. **Kepemilikan file, bukan kepemilikan fase.** Dua orang boleh bekerja di fase
   yang sama asalkan tidak menyentuh file yang sama (lihat §3).
3. **Kontrak beku.** `core-data`, `API.md`, migrasi SQL, dan `AndroidManifest.xml`
   app anak adalah wilayah satu pemilik. Perubahan di sana **selalu** butuh Anda.
4. **Jujur soal batasan.** GitHub free + repo private **tidak punya** branch
   protection (lihat §8). Gerbangnya adalah proses + penjaga CI, bukan kunci
   teknis. Jangan pernah mengklaim "sudah terkunci" bila belum.

---

## 2. Peran

| | **Pemilik** | **Kontributor baru** |
|---|---|---|
| Nama di dokumen | Pemilik | Kontributor |
| Hak repo | `admin` | `write` (boleh push **branch**, **bukan** `main`) |
| Tugas | Semua `core-data`, `app-parent`, `supabase/**`, dokumen kontrak; **satu-satunya yang merge** | Satu paket kerja (§4), branch sendiri |
| Boleh merge PR sendiri? | Ya | **Tidak pernah** |
| Boleh push ke `main`? | Ya | **Tidak** (dilarang aturan, dijaga CI) |
| Boleh menyentuh `core-data`? | Ya | **Tidak** — ajukan lewat PR terpisah ke Pemilik |

---

## 3. Peta Kepemilikan File

| Path | Pemilik | Kontributor |
|---|---|---|
| `app-child/**` (kecuali `AndroidManifest.xml`) | boleh review | **boleh ubah** |
| `app-child/src/main/AndroidManifest.xml` | **Pemilik** | usul lewat issue |
| `app-parent/**` | **Pemilik** | ✗ |
| `core-data/**` | **Pemilik** | ✗ |
| `core-policy/**` | **Pemilik** | ✗ (kecuali bug yang Anda tugaskan) |
| `core-ui/**` | Pemilik | **boleh tambah file baru**, ubah file lama → review ketat |
| `supabase/**` | **Pemilik** | ✗ |
| `API.md`, `DATABASE.md`, `RANCANGAN.md`, `PRD.md`, `ADR/**` | **Pemilik** | ✗ |
| `CHANGELOG.md` | Pemilik | boleh usul baris |
| `ROADMAP.md` | **Pemilik** | ✗ |
| `AGENTS.md`, `WORKFLOW.md`, `KOLABORASI.md` | **Pemilik** | ✗ |
| `app-child/src/test/**` | — | **boleh ubah** (ikut paket kerjanya) |

**Aturan konflik:** bila satu tugas menuntut menyentuh wilayah pemilik lain,
**berhenti dan buka issue**. Jangan "sekalian" mengubahnya di PR yang sama —
PR seperti itu akan ditolak walau kodenya benar.

---

## 4. Pembagian Kerja

### 4.1 Kontributor — Paket A: Agen Anak (`app-child`)

Rujukan: `ROADMAP.md` Fase 1 & 3, `PRD.md` FR-02/03/04.

| # | Tugas | File utama | Kenapa penting |
|---|---|---|---|
| A1 | `UsageStatsCollector` membaca pemakaian nyata | `app-child/.../usage/` (baru) | **Saat ini `EventRepository` tidak pernah dipanggil** → `app_events` kosong, `usage_daily` kosong, kartu "Aktivitas hari ini" belum benar (Larangan L8) |
| A2 | Foreground service + `BootReceiver` | `app-child/.../service/` (baru) | Tanpa ini pemakaian hanya terhitung saat launcher terbuka |
| A3 | Kirim event ke `POST /events/batch` + flush WorkManager | pakai `EventRepository` + `ChildApi.sendEvents` yang **sudah ada** | Endpoint server sudah jadi, tinggal pemanggil |
| A4 | Layar onboarding izin (Usage Access, notifikasi, autostart/baterai) | `app-child/.../onboarding/` (baru) | FR-02 AC4 + FR-03; tanpa ini A1 tidak jalan di HP nyata |
| A5 | Grant kedaluwarsa tepat waktu di launcher | `LauncherViewModel.kt` | Menutup celah "masih bisa buka setelah grant habis" |

Desain layar onboarding sudah ada: `desain/ui/onboarding-izin.png`.

**Tidak butuh `core-data` baru.** Semua kontrak yang dibutuhkan sudah ada. Bila
ternyata butuh, ajukan ke Pemilik (§3).

### 4.2 Pemilik — Paket B: Orang Tua + Server

| # | Tugas | File utama |
|---|---|---|
| B1 | ~~Edge function `schedules` (tulis jadwal) + `ScheduleRepository`~~ — **selesai**: Edge Function `schedules` (`POST /schedules?child_id=`, `PUT /schedules/{id}`, `DELETE /schedules/{id}`) + migrasi `0008` (`schedules.enabled`) + `ScheduleRepository.createSchedule/updateSchedule/deleteSchedule` + `ScheduleDraft` | `supabase/functions/schedules/`, `supabase/migrations/0008_schedules_enabled.sql`, `core-data/.../schedule/` |
| B2 | ~~Tab Jadwal (sekarang masih `Placeholder`)~~ — **selesai**: `ScheduleScreen` (kartu batas total harian + dialog, daftar jadwal dengan sakelar aktif/nonaktif + dialog tambah/sunting/hapus + pemilih aplikasi yang diizinkan) | `app-parent/.../jadwal/`, `MainActivity.kt` |
| B3 | ~~`daily_limit_min` diterima server~~ — **selesai**: batas per aplikasi (1..1440, hanya untuk `limited`) + dialog batas di tab Aplikasi; **batas total** semua aplikasi lewat `PUT /policy/daily-limit` + tabel `daily_limits` | `supabase/functions/policy-app-rules/index.ts`, `supabase/functions/policy-daily-limit/`, UI tab Aplikasi & Jadwal |
| B4 | QR pairing | `app-parent/.../pairing/`, `core-data/.../pairing/` |
| B5 | ~~Persetujuan privasi dicatat di server (FR-01 AC2)~~ — **selesai**: migrasi `0010` (`privacy_consents` + RLS hanya-baca + trigger audit ke `audit_log`), Edge Function `privacy-consent` (`POST`/`GET`), `PrivacyConsentRepository` + `ParentApi.consentStatus/recordConsent`, `SignInViewModel` mencatat persetujuan setelah sesi terbentuk dan **membatalkan sesi** bila gagal, tab Lainnya kini daftar tujuan (`MoreScreen`) + layar **Privasi & persetujuan**, plus teks lengkap Kebijakan Privasi v1 (`PrivacyPolicyDocument`, `PrivacyPolicyScreen`) dan dokumen publik (`docs/kebijakan-privasi.{md,html,css}`) | `supabase/migrations/0010_privacy_consent.sql`, `supabase/functions/privacy-consent/`, `core-data/.../consent/`, `app-parent/.../privasi/`, `app-parent/.../lainnya/`, `docs/` |
| B6 | ~~Perbarui `API.md`/`DATABASE.md`/`ROADMAP.md`~~ — **selesai** (termasuk untuk FR-15) | dokumen |
| B7 | ~~Ekspor & hapus permanen data anak (FR-15 AC1–AC2)~~ — **selesai**: migrasi `0011` (perbaikan trigger agar `delete from children` tidak gagal, `devices.auth_user_id`, `delete_child_data()` satu transaksi), Edge Function `child-data` (`GET` ekspor / `DELETE` hapus), `ChildDataRepository` + `ExportFileName`, layar **Data anak** (SAF `CreateDocument`, dialog konfirmasi hapus) | `supabase/migrations/0011_child_data_rights.sql`, `supabase/functions/child-data/`, `core-data/.../privacy/`, `app-parent/.../dataanak/` |

**Kenapa pembagian ini aman:** `PolicyEngine` sudah mengevaluasi `Schedule`
(termasuk lintas tengah malam), `PolicyMapper` sudah memetakan `schedules` dari
`/policy`, `PolicySnapshotCodec` sudah menyimpannya ke Room, dan tabel `schedules`
+ RLS sudah ada. Jadi begitu B1/B2 selesai, launcher anak **langsung** menegakkan
jadwal tanpa Kontributor mengubah apa pun. Begitu juga B3: launcher sudah membaca
`appLimitsMs`.

### 4.3 Bila Kontributor belum berpengalaman Android

Jangan beri Paket A. Beri **hanya B2 (Tab Jadwal)** — polanya bisa ditiru dari
`AppsScreen.kt`/`AppsViewModel.kt` yang sudah ada, dan tidak menyentuh
`core-data`. Sisa Paket B tetap di Pemilik.

---

## 5. Gerbang Konfirmasi (Alur Wajib)

```
Kontributor                          Pemilik
    │                                   │
    ├─ 1. buka Issue (template §2) ────►│
    │                                   ├─ setujui lingkup?  ── tidak ─► berhenti
    │◄────────── disetujui ─────────────┤
    │                                   │
    ├─ 2. branch feat/<slug>            │
    ├─ 3. kode + test                   │
    ├─ 4. push branch (BUKAN main)      │
    ├─ 5. buka PR ─────────────────────►│
    │                                   ├─ 6. CI hijau?
    │                                   ├─ 7. baca diff + jalankan sendiri
    │                                   ├─ 8. putuskan: setujui / minta ubah
    │◄── minta ubah (kembali ke 3) ─────┤
    │                                   ├─ 9. SQUASH MERGE (hanya Pemilik)
    │                                   └─ 10. hapus branch
```

### 5.1 Yang **wajib** konfirmasi Anda (tidak ada pengecualian)

- Semua perubahan di `core-data/**`, `supabase/**`, `AndroidManifest.xml`, `core-policy/**`.
- Perubahan perilaku yang terlihat pengguna (teks, alur layar, warna status).
- Perubahan kontrak: endpoint, field JSON, kolom DB, nama method repository.
- Penambahan dependensi Gradle (`libs.versions.toml`, `build.gradle.kts`).
- Penambahan izin Android.
- Perubahan `CHANGELOG.md`/`ROADMAP.md`.
- Apa pun yang menyentuh klaim di UI (Larangan L8) — mis. kata "terlindungi",
  "aktif", angka pemakaian.

### 5.2 Yang boleh jalan tanpa menunggu (tetap lewat PR)

- Menambah file **baru** di `app-child/**` sesuai paket kerja yang sudah disetujui.
- Menambah/mengubah test di `app-child/src/test/**`.
- Memperbaiki typo di komentar kode yang ia tulis sendiri.
- Refactor internal fungsi yang ia tulis sendiri, tanpa mengubah signature publik.

### 5.3 Definisi "disetujui"

PR disetujui hanya bila **semua** benar:

- [ ] Ruang lingkupnya sama dengan issue yang disetujui (tidak ada "sekalian").
- [ ] CI hijau (`ci.yml`).
- [ ] `automasi/check.sh` LULUS di mesin Anda.
- [ ] Test baru ada untuk logika baru, dan **terbukti gagal** bila perbaikan dicabut.
- [ ] Tidak ada data mock/contoh tampil sebagai data nyata.
- [ ] Tidak ada klaim kemampuan yang belum ada (Larangan L8).
- [ ] Dokumen terkait diperbarui bila kontrak berubah.
- [ ] Tidak menyentuh file milik Pemilik (§3).

---

## 6. Aturan Cabang, Commit, PR

### Branch
```
feat/<slug>      fitur baru          contoh: feat/usagestats-collector
fix/<slug>       perbaikan bug       contoh: fix/grant-expiry-launcher
test/<slug>      hanya test
docs/<slug>      hanya dokumen (Kontributor tidak perlu)
```
Dilarang: `main`, `master`, `dev`, nama tanpa slug.

### Commit (Conventional Commits, bahasa Indonesia)
```
feat(anak): kumpulkan pemakaian dari UsageStatsManager

<penjelasan mengapa, bukan sekadar apa. Sebut risiko bila salah.>
```
Scope yang dipakai: `anak`, `orangtua`, `server`, `data`, `ui`, `docs`, `test`.

### PR
Wajib memakai `.github/pull_request_template.md`. PR tanpa bagian **"Cara uji"**
yang bisa dijalankan orang lain akan dikembalikan tanpa dibaca isinya.

---

## 7. Checklist Review Pemilik (agar konsisten)

Saat membaca PR Kontributor, periksa berurutan:

1. **Lingkup** — apakah ada file di luar paket kerja? (`git diff --stat`)
2. **Kebenaran** — jalankan test-nya sendiri, jangan percaya deskripsi PR.
3. **Kejujuran** — apakah ada teks UI yang mengklaim lebih dari bukti?
4. **Test menangkap bug?** — cabut perbaikannya sementara, pastikan test gagal.
5. **Bocor antar-akun** — apakah state direset saat profil hilang/keluar?
6. **Izin Android** — apakah izin baru benar-benar dipakai?
7. **Komentar "mengapa"** — bukan komentar yang mengulang kode.
8. **Dokumen** — apakah kontrak berubah tanpa `API.md`/`DATABASE.md`?

---

## 8. Batasan GitHub Free (jujur)

Diverifikasi ke GitHub API pada repo ini:

| Fitur | Status |
|---|---|
| Branch protection `main` | ❌ `403` — butuh GitHub Pro atau repo publik |
| Rulesets | ❌ `403` — sama |
| CODEOWNERS (minta review otomatis) | ✅ jalan |
| Wajib PR untuk merge | ❌ tidak bisa dikunci |
| CI wajib hijau sebelum merge | ❌ tidak bisa dikunci |

**Yang dipakai sebagai pengganti:**

1. **Hak akses.** Kontributor diberi `write` (perlu untuk push branch). Ini berarti
   secara teknis ia **bisa** push ke `main` — dilarang aturan, bukan dilarang mesin.
2. **Penjaga CI `pr-only.yml`.** Setiap push ke `main` diperiksa: apakah commit itu
   berasal dari Pull Request? Bila tidak, workflow **gagal merah**. Ini tidak
   membatalkan push, tetapi membuat pelanggaran **terlihat** dan mudah dibatalkan.
3. **CODEOWNERS.** Setiap PR otomatis meminta review Anda.
4. **Kebiasaan.** Anda merge sendiri, selalu squash. Kontributor tidak pernah
   menekan tombol merge.

**Alternatif yang benar-benar mengunci (bila Anda mau):** beri Kontributor akses
**`read` saja**, ia bekerja di **fork** repo ini, dan mengirim PR dari fork. Ia
tidak akan punya hak push ke repo Anda sama sekali. Konsekuensinya: ia harus
menyinkronkan fork secara berkala, dan CI pada PR dari fork butuh persetujuan
manual untuk berjalan. Pilih ini bila Anda ingin jaminan mesin, bukan sekadar
aturan.

---

## 9. Ritme Kerja

| Kapan | Apa |
|---|---|
| Awal paket | Issue disetujui Pemilik |
| Harian | Kontributor lapor: sedang di file apa, hambatan apa |
| PR dibuka | Pemilik review dalam ≤ 1 hari kerja |
| Selesai paket | Pemilik perbarui `ROADMAP.md` + `CHANGELOG.md` |

**Eskalasi:** terblokir > 30 menit → tulis di issue, jangan menebak. Perlu
mengubah keputusan desain → berhenti, ajukan ke Pemilik.

---

## 10. Yang Tidak Didelegasikan

Pekerjaan berikut butuh kredensial/persetujuan Anda dan **tidak boleh** diserahkan:

- Deploy Supabase sungguhan (semua Edge Function baru masih diuji lewat server tiruan).
- Proyek Firebase/FCM untuk notifikasi.
- Keputusan produk (batas harian global vs per aplikasi, jadwal per hari vs seragam).
- Mengubah Non-Goals di `ADR/008` atau `RANCANGAN.md`.
- Merge ke `main`.
