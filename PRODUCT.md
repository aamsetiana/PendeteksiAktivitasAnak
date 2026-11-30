# Product

<!-- impeccable:product-schema 1 -->

## Platform

android

## Users

_Confirmed:_ Pilot pertama adalah **keluarga sendiri** — satu orang tua dan satu anak Sekolah Dasar, satu HP anak, satu orang tua memantau harian.

- **Orang tua** (35–45): mengatur aturan, menyetujui permintaan izin, menerima peringatan. Sibuk, bukan teknis; memakai HP sebagai alat bantu, bukan hobi.
- **Anak SD** (7–12): memakai HP untuk belajar, game, dan video; meminta izin sementara; perlu tahu alasan saat sesuatu diblokir.
- _Di masa depan (belum dikonfirmasi):_ pilot 3–5 keluarga dan distribusi APK yang lebih luas.

## Product Purpose

Memberi orang tua kendali yang jelas, adil, dan transparan atas penggunaan HP anak, tanpa perlu mengawasi sepanjang hari. Produk menegakkan "aturan rumah" secara otomatis, memungkinkan anak meminta izin dengan mudah, dan menjaga proteksi tetap aktif walau dicoba dimatikan.

**Sukses** = orang tua tenang (proteksi aktif hampir sepanjang waktu), aturan berlaku cepat, dan tidak menimbulkan konflik harian dengan anak.

## Positioning

Bukan aplikasi mata-mata: **aturan rumah digital yang bisa dilihat dan dimengerti anak**. Enforcement terjadi **lokal di HP anak** (bekerja offline), dengan **default allowlist** (semua terkunci, orang tua membuka yang boleh) dan **data minimal** (hanya aplikasi, domain, durasi — tanpa isi pesan/layar). Neighbor yang menyadap isi tidak bisa mengklaim transparansi ini; aplikasi berbayar tidak bisa mengklaim gratis dan offline-first sekaligus.

## Operating Context

- Orang tua menyiapkan HP anak lewat wizard pairing + izin (Accessibility, Usage Access, akses daftar aplikasi, notifikasi).
- Anak memakai HP sehari-hari; layar blokir muncul saat aplikasi/situs dilarang; tombol "Minta izin".
- Jaringan tidak selalu ada; aturan harus tetap berlaku offline, sinkron saat online.
- Perangkat: Android 8.0+ (minSdk 26). Prioritas onboarding per merek (dikonfirmasi): **Xiaomi/Redmi (MIUI), Oppo/Vivo (ColorOS/Funtouch), Samsung (One UI)**.
- Mode Device Owner (HP baru/reset) sebagai jalur keamanan lebih tinggi; mode Standar untuk HP yang sudah dipakai.

## Capabilities and Constraints

**Kapabilitas (terkonfirmasi dari rancangan):**
- Menampilkan aktivitas aplikasi & durasi, timeline, dan web domain.
- Aturan per-aplikasi & per-kategori: izinkan / blokir / batasi durasi.
- Jadwal (jam belajar, tidur) & batas waktu harian.
- Permintaan izin + izin sementara (grant) dengan hitung mundur.
- Filter web berbasis DNS lokal + SafeSearch.
- Proteksi anti-hapus (Device Admin / Device Owner) + layar PIN + deteksi tamper + peringatan.
- Kid Launcher opsional.

**Batasan yang diikat (dikonfirmasi):**
- **Wajib tanpa SDK iklan/pelacak.** Child Agent hanya memakai Crashlytics; tanpa analitik perilaku pihak ketiga (ADR-008).
- **Bahasa Indonesia saja dulu** untuk UI & pesan; i18n ditunda.
- **Gratis, tanpa langganan** — harus muat dalam kuota gratis Supabase/FCM/GitHub Actions.
- **Batas jujur:** filter DNS tidak dapat melihat isi di dalam HTTPS/bundel aplikasi; jangan menjanjikan lebih.

**Teknis:** Kotlin + Jetpack Compose, MVVM + Clean Architecture, Hilt, Room, WorkManager; backend Supabase (Postgres + RLS + Edge Functions) + FCM.

**Belum diputuskan:** cakupan lokasi opsional (fase 8), multi-orang-tua/peran, versi web/iOS.

## Brand Commitments

- Nama produk: **Penjaga Anak** (Child Agent = "Penjaga Anak").
- Nada bicara: **hangat, jujur, tidak menghakimi**; bahasa Indonesia sederhana. Menjelaskan alasan blokir dengan ramah kepada anak; transparan kepada orang tua.
- Perilaku non-negosiasi: transparan (tanpa menyembunyikan aplikasi dari anak), fail-safe (gagal → terkunci/tandai, bukan terbuka), data minimal.

## Evidence on Hand

- Spesifikasi lengkap di repo: `RANCANGAN.md`, `PRD.md`, `API.md`, `DATABASE.md`, `SECURITY-PRIVACY.md`, `TESTING.md`, `ADR/`.
- **Belum ada:** kode aplikasi, aset visual, logo, tangkapan layar, testimoni, data pengguna nyata. Jangan mengarang bukti/screenshot/testimoni pada karya desain apa pun.

## Product Principles

1. **Transparan, bukan diam-diam.** Anak tahu HP-nya dijaga; orang tua melihat alasan.
2. **Default aman.** Allowlist dulu; bantu orang tua membuka dengan mudah, bukan memblokir lebih banyak.
3. **Andal offline, jujur soal batas.** Tegakkan lokal; jangan klaim melebihi kemampuan.
4. **Hormati privasi anak.** Nama aplikasi & domain saja — tidak ada isi pesan/layar.
5. **Bisa dilepas dengan sah.** Orang tua selalu punya jalur verifikasi untuk mematikan/menghapus.

## Accessibility & Inclusion

- Target minimum sentuh **48×48 dp**; ikon besar & teks jelas untuk anak.
- Ikuti **Material 3** dan skala huruf sistem (sp), dukung dark theme dan penyesuaian ukuran font.
- Layar blokir & minta izin harus bisa dipahami anak SD (kalimat pendek, alasan jelas).
