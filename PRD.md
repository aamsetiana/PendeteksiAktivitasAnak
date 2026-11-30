# PRD — Penjaga Anak (Product Requirements Document)

> **Versi:** 1.0
> **Produk:** Penjaga Anak — aplikasi kontrol orang tua Android untuk anak Sekolah Dasar
> **Status:** Draf untuk persetujuan PO
> **Rujukan desain teknis:** `RANCANGAN.md`
> **Panduan kontribusi:** `AGENTS.md`

---

## 1. Latar Belakang & Masalah

Orang tua anak SD menghadapi dilema: HP dibutuhkan untuk belajar & komunikasi, tetapi juga menjadi pintu masuk game berlebihan, konten tidak sesuai, dan penggunaan tanpa batas waktu.

Masalah yang ada saat ini:
1. **Sulit dipantau.** Orang tua sibuk; tidak bisa mengawasi sepanjang hari.
2. **Sulit dibatasi.** Reminder manual mudah diabaikan anak; sengketa berulang.
3. **Solusi yang ada mahal atau invasif.** Banyak aplikasi parental control berbayar, atau justru "mata-mata" yang merusak kepercayaan.
4. **Aplikasi parental control mudah di-bypass.** Anak mematikan izin, menghapus aplikasi, atau memakai HP lain.

**Peluang:** aplikasi gratis, transparan, dan tahan bypass yang menjadikan aturan rumah sebagai kesepakatan digital — bukan pengawasan diam-diam.

---

## 2. Tujuan & Metrik Keberhasilan

### 2.1 Tujuan produk
- Membantu orang tua **membatasi & menjadwalkan** penggunaan HP anak dengan cara yang jelas.
- Memungkinkan anak **minta izin** dengan mudah tanpa konflik.
- Menjaga proteksi **tetap aktif** walau anak mencoba mematikannya.
- Menghormati privasi anak (tanpa menyadap isi).

### 2.2 Metrik keberhasilan (untuk pilot 3–5 keluarga)

| Metrik | Target |
|---|---|
| Proteksi aktif (protection_ok) | ≥ 95% waktu pada perangkat pilot |
| Waktu aturan berlaku setelah diubah | < 10 detik (online) |
| Event sampai ke server | < 5 menit (online) |
| Kebutuhan intervensi manual orang tua | Menurun dari minggu ke minggu |
| Kepuasan orang tua (survey 1–5) | ≥ 4 |
| Anak dapat meminta izin tanpa bantuan | ≥ 90% percobaan |

---

## 3. Target Pengguna & Persona

| Persona | Deskripsi | Kebutuhan | Rasa sakit |
|---|---|---|---|
| **Orang tua** (35–45) | Sibuk, paham HP dasar, bukan teknis | Cepat atur, cepat tahu, yakin proteksi tak dimatikan | Ribet, konflik dengan anak |
| **Anak SD** (7–12) | Aktif, senang game/video | Minta izin mudah, HP tidak terasa "rusak" | Bingung kenapa diblokir |
| **Orang tua pilot** | Bersedia mencoba, memberi umpan balik | Dapat APK, onboarding jelas | Takut memata-matai anak |

**Asumsi MVP:** satu HP = satu anak = satu Child Agent = satu keluarga.
**Asumsi perangkat:** Android 8.0+ (minSdk 26). Sebagian besar merek populer (Xiaomi/Oppo/Vivo/Samsung/Huawei).

---

## 4. Ruang Lingkup

### 4.1 Dalam lingkup (In-scope)
- Pairing orang tua ↔ HP anak.
- Menampilkan aktivitas (aplikasi, durasi, domain).
- Aturan per-aplikasi & per-kategori (izinkan/blokir/batasi).
- Jadwal (jam belajar, tidur) & batas harian.
- Permintaan izin + izin sementara.
- Filter web (DNS) dasar + SafeSearch.
- Proteksi anti-hapus (mode Standar & Device Owner).
- Deteksi tamper + peringatan.
- Kid Launcher (opsional).

### 4.2 Di luar lingkup (Out-of-scope — Non-Goals)
- Membaca isi pesan/chat, tangkapan layar, rekaman suara, keylogger.
- Pelacakan lokasi real-time (opsional fase 8 saja).
- Kontrol konten tingkat media sosial (hanya domain/aplikasi + kategori).
- Multi-orang tua dengan peran kompleks.
- iOS & web pada MVP.

### 4.3 Asumsi & ketergantungan
- Supabase gratis tersedia; FCM tersedia.
- Orang tua bersedia menjalankan onboarding izin di HP anak.
- Koneksi internet tidak selalu ada (harus offline-capable).

---

## 5. Functional Requirements (FR)

Prioritas: **P0** = MVP wajib, **P1** = sangat penting, **P2** = opsional/fase lanjut.
Setiap FR punya **ID**, **user story**, dan **acceptance criteria (AC)**.

### FR-01 — Akun & Persetujuan (P0)
**Sebagai** orang tua, **saya ingin** mendaftar dan memberi persetujuan privasi **agar** penggunaan sah menurut UU PDP.
- AC1: Daftar/login email + sandi berhasil dalam < 1 menit.
- AC2: Persetujuan privasi tercatat (versi + waktu).
- AC3: Tidak bisa memakai app tanpa persetujuan.

### FR-02 — Pairing Perangkat Anak (P0)
**Sebagai** orang tua, **saya ingin** menghubungkan HP anak dengan aman.
- AC1: Orang tua membuat kode 6 digit/QR (berlaku ±10 menit, sekali pakai).
- AC2: HP anak memakai kode → mendapat token perangkat terbatas.
- AC3: Kode kedaluwarsa tidak bisa dipakai ulang.
- AC4: Pairing memandu wizard izin (Usage Access, Accessibility, dll).

### FR-03 — Onboarding Izin (P0)
**Sebagai** orang tua, **saya ingin** dipandu memberi izin yang diperlukan.
- AC1: Setiap izin punya penjelasan bahasa manusia.
- AC2: Onboarding per merek (Autostart, Battery) tersedia.
- AC3: Setelah selesai, status "terlindungi" tampil di Parent App.

### FR-04 — Lihat Aktivitas (P0)
**Sebagai** orang tua, **saya ingin** melihat aplikasi & durasi anak.
- AC1: Timeline aplikasi + durasi harian.
- AC2: Data muncul < 5 menit setelah aktivitas (online).
- AC3: Tampil "sedang membuka: …" di Beranda.
- AC4: Saat offline, data tampil setelah sinkron.

### FR-05 — Aturan Aplikasi (P0)
**Sebagai** orang tua, **saya ingin** mengizinkan/memblokir/membatasi aplikasi.
- AC1: Daftar aplikasi terpasang dengan status.
- AC2: Ubah status berlaku < 10 detik (online).
- AC3: Saat offline, aturan terakhir tetap ditegakkan.
- AC4: Aplikasi baru default "menunggu persetujuan".

### FR-06 — Layar Blokir (P0)
**Sebagai** anak, **saya ingin** tahu kenapa aplikasi diblokir dan bagaimana minta izin.
- AC1: Aplikasi terblokir → layar blokir ramah anak muncul.
- AC2: Ada tombol "Minta izin".
- AC3: Setelah menutup layar, kembali ke Home.

### FR-07 — Permintaan Izin & Grant (P0)
**Sebagai** anak, **saya ingin** minta izin sementara; **sebagai** orang tua **saya ingin** menyetujui menolak.
- AC1: Anak membuat permintaan → orang tua menerima notifikasi.
- AC2: Orang tua setuju 15/30/60 menit / sampai hari ini / tolak.
- AC3: Grant berlaku sampai kedaluwarsa lalu otomatis terkunci lagi.
- AC4: Permintaan tidak diputuskan → auto-expire.

### FR-08 — Jadwal (P1)
**Sebagai** orang tua, **saya ingin** mengatur jam belajar/tidur.
- AC1: Jadwal mendukung hari tertentu & lintas tengah malam.
- AC2: Mode `lock_all` dan `allow_only` (allowlist).
- AC3: Saat jadwal aktif, hanya paket yang diizinkan terbuka.

### FR-09 — Batas Waktu Harian (P1)
**Sebagai** orang tua, **saya ingin** membatasi durasi harian per aplikasi/kategori.
- AC1: Melewati batas → aplikasi terkunci sampai besok.
- AC2: Hitungan reset harian pada zona waktu perangkat.

### FR-10 — Filter Web (P1)
**Sebagai** orang tua, **saya ingin** memblokir situs tidak sesuai.
- AC1: Domain di blocklist → halaman "Situs dikunci".
- AC2: Allow/block domain manual berfungsi.
- AC3: SafeSearch dipaksa.
- AC4: VPN dicabut → peringatan + layar kunci.

### FR-11 — Proteksi Anti-Hapus (P0)
**Sebagai** orang tua, **saya ingin** aplikasi tidak bisa dihapus/dimatikan anak.
- AC1: Mode Standar memblokir uninstall selama admin aktif.
- AC2: Membuka App info/Device admin → layar PIN.
- AC3: Mode Device Owner memblokir uninstall & factory reset.

### FR-12 — Deteksi Tamper & Peringatan (P0)
**Sebagai** orang tua, **saya ingin** diberi tahu jika proteksi dimatikan.
- AC1: Izin dicabut, VPN mati, admin dinonaktifkan, jam diubah, offline → peringatan.
- AC2: Peringatan muncul di Parent App + push.
- AC3: Status perangkat berubah "perlu tindakan".

### FR-13 — Kid Launcher (P2)
**Sebagai** anak, **saya ingin** melihat hanya aplikasi yang diizinkan.
- AC1: Launcher menampilkan app yang diizinkan (ikon besar).
- AC2: Bisa dimatikan orang tua.

### FR-14 — Laporan (P2)
**Sebagai** orang tua, **saya ingin** ringkasan mingguan.
- AC1: Ringkasan durasi & tren per minggu.

### FR-15 — Privasi & Hak Data (P0)
**Sebagai** orang tua, **saya ingin** mengontrol data.
- AC1: Ekspor data anak.
- AC2: Hapus semua data anak.
- AC3: Retensi event 7–30 hari.

---

## 6. Non-Functional Requirements (NFR)

| ID | Kategori | Kebutuhan |
|---|---|---|
| NFR-01 | Keamanan | RLS ketat; token perangkat terbatas; TLS semua jalur; PIN di-hash |
| NFR-02 | Privasi | Tanpa isi pesan/layar; tanpa SDK iklan/pelacak; retensi terbatas |
| NFR-03 | Keandalan | Enforcement lokal; fail-safe; at-least-once event + dedup |
| NFR-04 | Performa | Ubah aturan < 10 dtk (online); event < 5 mnt; UI < 100 ms |
| NFR-05 | Baterai | < 5% per 24 jam |
| NFR-06 | Kompatibilitas | minSdk 26; matriks 5 merek HP populer |
| NFR-07 | Ketahanan | Bertahan setelah reboot; watchdog; FCM build-wake |
| NFR-08 | Aksesibilitas UX | Teks jelas, ramah anak, target sentuh besar |
| NFR-09 | Biaya | Dalam kuota gratis; hemat event |
| NFR-10 | Observabilitas | Crashlytics, health check, backup mingguan |

---

## 7. Alur Pengguna Utama

### 7.1 Setup awal (orang tua)
1. Daftar + setujui privasi → buat profil anak (nama, usia → `age_profile`).
2. Buka HP anak → buat kode pairing → pasang Child Agent → masukkan kode.
3. Jalankan wizard izin → set Autostart/Battery → status "terlindungi".
4. Atur aturan awal (allowlist default) → selesai.

### 7.2 Anak minta izin
1. Anak buka app terblokir → layar blokir → "Minta izin" (+ alasan singkat).
2. Orang tua terima push → putuskan (mis. 30 menit).
3. HP anak menerima grant → app terbuka dengan hitung mundur.
4. Setelah kedaluwarsa → terkunci lagi.

### 7.3 Orang tua mengubah aturan
1. Buka Aturan Aplikasi → ubah status.
2. Simpan → `policy_version++` → FCM → HP anak menerapkan.
3. Parent App menampilkan "diterapkan" (ack).

### 7.4 Anak mencoba mematikan proteksi
1. Anak buka App info/Device admin → layar PIN muncul.
2. Anak salah PIN beberapa kali → lockout.
3. Anak mencoba cabut izin/VPN/admin → peringatan ke orang tua.

---

## 8. Persyaratan UX (Ringkas)

- Aksi umum (blokir, setujui) ≤ 2 ketukan dari Beranda.
- Layar blokir: bahasa positif, alasan jelas ("Waktu belajar").
- Warna & ikon konsisten (Material 3), teks minimal 16 sp untuk anak.
- Tidak ada dark pattern atau menyembunyikan informasi privasi.

---

## 9. Ketergantungan & Asumsi Teknis
- Supabase (Postgres, RLS, Edge Functions, Realtime).
- Firebase Cloud Messaging.
- GitHub Actions/Releases/Pages.
- Izin Android & kebijakan Play (Accessibility, VPN, `QUERY_ALL_PACKAGES`).

---

## 10. Peta Rilis

| Rilis | Isi | Fase |
|---|---|---|
| **MVP pilot (internal)** | FR-01..07, FR-11, FR-12 | 0–3 |
| **Beta keluarga** | + FR-08, 09, 10 | 3–4 |
| **Rilis lengkap** | + FR-13, 14, mode Device Owner | 5–6 |
| **Pasca rilis** | Play Store, lokasi opsional, web/iOS | 8 |

---

## 11. Risiko Produk
Lihat detal di `RANCANGAN.md` §9. Ringkas: kebijakan Play, vendor kill, bypass, akurasi kategori, kuota gratis, kepercayaan anak.

---

## 12. Persetujuan (Sign-off)

| Peran | Nama | Tanggal |
|---|---|---|
| Product Owner | | |
| Tech Lead | | |
| QA | | |

---

## Lampiran — Matriks Prioritas

| Prioritas | Arti | Contoh FR |
|---|---|---|
| P0 | Wajib MVP; tanpa ini produk tidak berfungsi | 01, 02, 03, 04, 05, 06, 07, 11, 12, 15 |
| P1 | Sangat penting; jadwal & web | 08, 09, 10 |
| P2 | Opsional / fase lanjut | 13, 14 |
