# AGENTS.md — Panduan Kontributor & Agen AI untuk Proyek "Penjaga Anak"

> **Baca file ini dulu sebelum menyentuh kode atau dokumen lain.**
> Dokumen ini menjelaskan peran, aturan kerja, dan batasan untuk siapa pun (manusia maupun agen AI) yang berkontribusi pada proyek ini.
>
> Sumber kebenaran desain: **`RANCANGAN.md`**. Kebutuhan produk: **`PRD.md`**. Kontrak teknis: **`API.md`**, **`DATABASE.md`**. Alur kerja: **`WORKFLOW.md`**. Keputusan: **`ADR/`**. Alat bantu agen: **`TOOLING.md`**.

---

## 1. Ringkasan Proyek (untuk orientasi cepat)

- **Nama produk:** Penjaga Anak
- **Apa ini:** Aplikasi kontrol orang tua untuk anak Sekolah Dasar (Android). Dua app + satu backend.
  - **Child Agent** (HP anak): menegakkan aturan, mencatat aktivitas, anti-hapus.
  - **Parent App** (HP orang tua): atur aturan, lihat aktivitas, setujui izin, terima peringatan.
  - **Backend:** Supabase (Postgres + Auth + Realtime + Edge Functions) + Firebase Cloud Messaging.
- **Teknologi:** Kotlin + Jetpack Compose, MVVM + Clean Architecture, Hilt, Room, WorkManager, `minSdk 26`.
- **Biaya:** nol (tier gratis Supabase, FCM, GitHub Actions).

---

## 2. Peran & Tanggung Jawab

### 2.1 Peran Manusia

| Peran | Tanggung jawab | Batasan |
|---|---|---|
| **Product Owner (PO)** | Menetapkan prioritas, menerima/menolak fitur, menyetujui perubahan PRD | Tidak menulis kode tanpa review |
| **Tech Lead / Arsitek** | Menjaga konsistensi arsitektur, menyetujui ADR, code review | Harus merujuk `RANCANGAN.md` |
| **Developer Android** | Implementasi Child Agent & Parent App | Wajib menambah unit test untuk logika |
| **Backend Engineer** | Skema, RLS, Edge Functions, cron | Wajib menulis uji RLS |
| **QA** | Uji fungsional, tamper, baterai, matriks perangkat | Memakai `TESTING.md` |
| **Orang tua pilot** | Memberi umpan balik nyata | Data pilot anonim saat dilaporkan |

### 2.2 Peran Agen AI

Agen AI **boleh**:
- Menulis/mengubah kode di modul yang ditugaskan.
- Menulis dan memperbarui unit test.
- Membuat draf dokumen yang dirujuk (`API.md`, `DATABASE.md`, dsb.) **sesuai** `RANCANGAN.md` & `PRD.md`.
- Membuat migrasi SQL, Edge Function, workflow CI.

Agen AI **tidak boleh** (harus menunggu persetujuan manusia):
- Mengubah **Non-Goals** di `RANCANGAN.md` §1.5.
- Menambah izin Android baru (Accessibility, VPN, `QUERY_ALL_PACKAGES`, lokasi) tanpa pembaruan dokumen + persetujuan Tech Lead.
- Mengubah keputusan yang ditandai "Keputusan Final".
- Menambahkan SDK pihak ketiga, iklan, atau pelacak (dilarang mutlak di Child Agent).
- Memasukkan data rahasia/kredensial ke repo.
- Menyentuh jalur pembayaran atau Play Store tanpa izin eksplisit.

### 2.3 Alat bantu agen (skills terpasang)

Proyek ini sudah memasang lima *agent skill* dan satu alat desain **FigCraft** (lihat **`TOOLING.md`** untuk pemakaian detail). Manfaatkan sesuai tugas:

| Skill / alat | Kapan dipakai |
|---|---|
| **security-audit** | Audit keamanan menyeluruh (RLS, token perangkat, VPN, deep-link, IPC lokal). Wajib sebelum rilis besar. |
| **impeccable** | Desain/`critique`/`audit` UI Compose (native mode), aksesibilitas, `DESIGN.md`. |
| **hallmark** | Merancang halaman/situs baru (mis. landing page privasi) yang tidak terlihat AI-generated. |
| **ECC** | Alur `plan → test → review → verify`; skill `tdd-workflow`, `verification-loop`, `architecture-decision-records`. |
| **graphify** | Memetakan keterkaitan modul/kontrak sebelum perubahan besar; `query`/`path`/`explain`. |
| **FigCraft** (MCP) | Sumber desain: `desain/penjaga-anak-ui.figcraft`. Tambah/ubah layar, audit kontras (`design.audit`), ekspor PNG & **Android Vector Drawable**. Token warna disalin ke `core-ui/.../theme/Color.kt`. Headless & tanpa jaringan. |

> Ingat Larangan Keras (§5). Skill hanya membantu; keputusan tetap mengikuti dokumen ini.
>
> **Otomatisasi sudah aktif** — lihat **`AUTOMASI.md`**. Setup sekali: `bash automasi/setup.sh`. Verifikasi: `automasi/check.sh` (`--full` untuk audit lengkap). Git hooks & CI (`.github/workflows/`) menjalankan pemeriksaan otomatis.

---

## 3. Aturan Kerja (Definition of Ready → Done)

### 3.1 Sebelum mulai tugas (Ready)
1. Tugas punya referensi ke bagian `PRD.md` atau `RANCANGAN.md`.
2. Cakupan jelas: file/modul yang disentuh, di luar itu **jangan** diubah.
3. Ada kriteria penerimaan (acceptance criteria) yang bisa diuji.

### 3.2 Saat mengerjakan
1. **Read before write.** Baca kode sekitar sebelum mengubah.
2. **Satu perubahan = satu tujuan.** Jangan mencampur refactor dengan fitur.
3. **Ikuti pola yang ada.** Jangan mengganti arsitektur tanpa ADR.
4. **Test dulu atau sertakan.** Logika `core-policy` wajib unit test.
5. **Tidak ada dead code / handler kosong.** Kalau belum diimplementasi, tandai `TODO(fase-N):` dengan rujukan.

### 3.3 Setelah selesai (Done)
- [ ] Kode kompilasi (`./gradlew assembleDebug` / `:core-policy:test`)
- [ ] Lint bersih (`./gradlew lint`)
- [ ] Unit test lulus, cakupan modul logika tidak turun
- [ ] Dokumen terkait diperbarui bila ada perubahan perilaku/kontrak
- [ ] Tidak ada kredensial di diff
- [ ] Tidak ada perubahan di luar cakupan tugas

---

## 4. Konvensi Kode

### 4.1 Umum
- **Bahasa kode & nama variabel:** Inggris.
- **Komentar untuk konsep rumit:** Indonesia boleh, tapi konsisten per file.
- **Format:** `ktlint`/`spotless` wajib. Jangan ubah format file yang tidak disentuh.
- **Impor eksplisit**, hindari wildcard (kecuali Compose).

### 4.2 Arsitektur per lapisan
```
ui/      → Composable, ViewModel (UI state immutable, sealed class)
domain/  → UseCase murni, tidak tahu Android
data/    → Repository, API client, DAO (tidak memanggil API dari UI)
```
- **View → ViewModel → UseCase → Repository.** UI tidak pernah memanggil Room/OkHttp langsung.
- **State:** `StateFlow<UiState>` + sealed interface; tidak ada mutable state publik.
- **Error:** hasil dibungkus `Result`/`sealed class Outcome`; jangan swallow error.

### 4.3 Nama file & paket
- Satu kelas utama per file, nama = nama kelas.
- Paket akar: `id.penjagaanak.child`, `id.penjagaanak.parent`, `id.penjagaanak.core.*`.

### 4.4 `core-policy` (paling ketat)
- **Tanpa dependensi Android** (`android.*` dilarang).
- Waktu lewat `java.time` dengan `Clock` di-inject (bisa diuji).
- Setiap `ReasonCode` wajib minimal satu unit test.
- Fungsi murni: input sama → output sama.

---

## 5. Larangan Keras (Hard Rules)

| # | Larangan | Alasan |
|---|---|---|
| L1 | Tidak boleh menyadap isi pesan, layar, kamera, mikrofon, tangkapan layar | Non-Goal + UU PDP |
| L2 | Tidak boleh menyembunyikan aplikasi dari anak (hidden app) | Prinsip transparansi |
| L3 | Tidak boleh menambah SDK iklan/pelacak di Child Agent | Privasi |
| L4 | Tidak boleh menyimpan kredensial/token di repo atau log | Keamanan |
| L5 | Tidak boleh melonggarkan RLS tanpa uji | Keamanan data |
| L6 | Tidak boleh membuat aturan yang "fail-open" (gagal → terbuka) | Fail-safe |
| L7 | Tidak boleh mengubah `minSdk`/stack tanpa ADR | Stabilitas |
| L8 | Tidak boleh mock data palsu yang tampil ke user sebagai data nyata | Kepercayaan |

---

## 6. Alur Git & Commit

### 6.1 Branch
```
main          → selalu hijau (protected)
feat/<slug>   → fitur baru
fix/<slug>    → perbaikan bug
chore/<slug>  → infra/tooling
docs/<slug>   → dokumen saja
```
Format slug: huruf kecil, tanda hubung.

### 6.2 Commit (Conventional Commits)
```
<type>(<scope>): <ringkas 50 char>

<penjelasan singkat apa & kenapa>
Refs: RANCANGAN §3.2 / PRD FR-12
```
- `type`: `feat|fix|docs|test|refactor|chore|perf|ci`.
- `scope`: `policy|child|parent|db|api|ci|docs`.
- Satu commit = satu perubahan logis.

### 6.3 Pull Request
- Deskripsi memuat: tujuan, ruang lingkup, cara uji, referensi dokumen.
- Wajib ≥1 reviewer (Tech Lead untuk perubahan arsitektur).
- CI hijau sebelum merge. No force-push ke `main`.

---

## 7. Cara Agen AI Bekerja di Repo Ini

### 7.1 Urutan berpikir (wajib)
1. Identifikasi **bagian dokumen** yang menjadi acuan tugas.
2. Petakan file yang akan diubah; konfirmasi tidak ada konflik dengan modul lain.
3. Implementasi **minimal** yang memenuhi acceptance criteria.
4. Tambah/ubah test yang relevan.
5. Perbarui dokumen bila ada perubahan kontrak (API/skema/aturan).
6. Ringkas perubahan + risiko ke manusia.

### 7.2 Batasan agen AI
- **Jangan** menebak ID rahasia, kredensial, atau konfigurasi yang tidak tersedia; tanyakan.
- **Jangan** menjalankan perintah destruktif (`rm -rf`, reset DB produksi, force push).
- **Jangan** berkomentar "saya sudah menguji" tanpa benar-benar menjalankannya.
- **Jangan** membuat file di luar struktur proyek yang disepakati (`RANCANGAN.md` §6).
- Jika instruksi manusia bertentangan dengan dokumen ini → **berhenti dan tanyakan**.

### 7.3 Format laporan akhir agen
```
## Ringkasan
<apa yang diubah, 1–3 baris>

## Rujukan
<RANCANGAN §x / PRD FR-y>

## File yang diubah
- path — alasan

## Uji
<perintah yang dijalankan + hasil>

## Risiko / Catatan
<hal yang perlu diperhatikan>
```

---

## 8. Struktur Repo & Kepemilikan Modul

```
/app-child      → Child Agent
/app-parent     → Parent App
/core-policy    → PolicyEngine (Kotlin murni)
/core-data      → model, Room, repository, API client
/core-ui        → tema & komponen bersama
/supabase       → migrasi SQL, RLS, Edge Functions
/.github        → CI/CD
/docs           → dokumen (RANCANGAN, PRD, API, DATABASE, dll.)
/ADR            → catatan keputusan arsitektur
```

| Modul | Pemilik utama | Agen boleh? |
|---|---|---|
| `core-policy` | Tech Lead | Ya, dengan unit test wajib |
| `app-child` | Developer Android | Ya, area izin/servis butuh review |
| `app-parent` | Developer Android | Ya |
| `core-data` | Developer | Ya, kontrak API wajib rujuk `API.md` |
| `supabase` | Backend Engineer | Ya, RLS butuh uji |
| `.github` | DevOps | Ya, hati-hati secret |

---

## 9. Kredensial & Konfigurasi
- Semua secret lewat **GitHub Secrets** / `local.properties` (di-gitignore).
- Jangan pernah hardcode API key, service role key Supabase, atau FCM server key.
- File contoh: `local.properties.example`, `.env.example` (tanpa nilai asli).

---

## 10. Komunikasi & Eskalasi
- **Blokir > 30 menit** → tulis di issue/PR, tandai Tech Lead.
- **Menemukan celah desain** → buat draf ADR (`ADR/00X-*.md`), jangan diputuskan sendiri.
- **Konflik dokumen** → `RANCANGAN.md` menang atas dokumen turunan; `PRD.md` menang atas preferensi subjektif.

---

## 11. Checklist Cepat Sebelum Mengirim Perubahan
- [ ] Sesuai bagian dokumen rujukan
- [ ] Tidak melanggar Larangan Keras (§5)
- [ ] Ada test untuk logika baru
- [ ] Lint & build hijau
- [ ] Dokumentasi/kontrak diperbarui bila perlu
- [ ] Laporan akhir ditulis sesuai §7.3
