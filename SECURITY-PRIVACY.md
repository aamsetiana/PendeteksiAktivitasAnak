# SECURITY-PRIVACY.md — Keamanan, Privasi & Kepatuhan

> Rujukan: `RANCANGAN.md` §10, §5.2. Dokumen ini menjabarkan jaminan, ancaman, dan kontrol.

---

## 1. Prinsip

1. **Data minimal** — hanya aplikasi, domain, durasi. Tidak ada isi pesan/layar.
2. **Transparan** — anak tahu HP dijaga; tidak ada penyembunyian.
3. **Fail-safe** — gagal → terkunci/tandai tidak terlindungi, bukan terbuka.
4. **Hak subjek data** — persetujuan, akses/ekspor, hapus, retensi terbatas.
5. **Tanpa monetisasi data** — tanpa SDK iklan/pelacak di Child Agent.

---

## 2. Kepatuhan UU PDP No. 27/2022 (Indonesia)

| Kewajiban | Implementasi |
|---|---|
| Dasar pemrosesan | Persetujuan orang tua/wali; dicatat versi + waktu + identitas pemberi di `privacy_consents` (`DATABASE.md` §5.4, `API.md` §6a) |
| Transparansi | Teks lengkap Kebijakan Privasi v1 di dalam aplikasi (`PrivacyPolicyScreen`, dapat dibaca dari layar masuk & tab Lainnya) dan salinan publik di `docs/kebijakan-privasi.md` serta `docs/kebijakan-privasi.html` (siap GitHub Pages; Pages belum diaktifkan di repo) |
| Minimisasi | Hanya app/domain/durasi; tanpa isi |
| Keamanan | TLS, RLS, token perangkat terbatas, PIN hash |
| Hak akses | Ekspor data anak (JSON) — layar **Data anak**, `API.md` §6b |
| Hak hapus | Tombol "Hapus permanen data anak" (satu transaksi + cascade, akun auth perangkat ikut dihapus) — layar **Data anak** |
| Retensi | Event 7–30 hari; agregat lebih lama dengan alasan |
| Akuntabilitas | `audit_log` (termasuk satu baris bukti per penghapusan anak), dokumentasi ini |

---

## 3. Model Ancaman (Threat Model)

| # | Ancaman | Aktor | Dampak | Kontrol |
|---|---|---|---|---|
| T1 | Anak menonaktifkan izin (Accessibility/Usage) | Anak | Proteksi mati | Cek berkala + alert + layar kunci |
| T2 | Anak mematikan VPN | Anak | Filter web mati | `onRevoke` + alert + always-on (Device Owner) |
| T3 | Anak menghapus aplikasi | Anak | Proteksi hilang | Device Admin / Device Owner + layar PIN |
| T4 | Factory reset / safe mode | Anak | Semua mati | Device Owner `DISALLOW_FACTORY_RESET/SAFE_BOOT` + deteksi offline |
| T5 | Anak memakai HP lain | Anak | Tidak terpantau | Komunikasi keluarga; Non-Goal untuk melacak HP lain |
| T6 | Manipulasi jam | Anak | Buka jadwal | Waktu tepercaya (`elapsedRealtime` + server) |
| T7 | Pencurian token perangkat | Pihak lain | Akses data | Token terbatas + revokable + Keystore |
| T8 | Kebocoran lintas keluarga | Bug backend | Pelanggaran privasi | RLS + uji RLS wajib |
| T9 | Token/kredensial di repo/log | Dev | Kompromi | Secret manager, review, `.gitignore` |
| T10 | Penyalahgunaan oleh orang dewasa (stalkerware) | Pengguna jahat | Bahaya | Transparansi wajib, tidak menyadap isi, bisa dilepas |

---

## 4. Kontrol Teknis

### 4.1 Autentikasi & Otorisasi
- Orang tua: Supabase Auth (email/sandi, token user).
- Persetujuan privasi: ditulis **hanya** oleh Edge Function `privacy-consent` (service role); tabel `privacy_consents` tanpa policy tulis dan identitas pemberi diambil dari sesi, bukan body.
- Hak subjek data: ekspor & hapus hanya lewat Edge Function `child-data` (service role) yang memeriksa kepemilikan anak secara eksplisit; `delete_child_data()` hanya bisa dieksekusi `service_role` (EXECUTE dicabut dari `public`/`anon`/`authenticated`) karena menerima `p_actor` dari pemanggil.
- Perangkat anak: token terbatas dengan klaim `device_id`; hanya baca aturan anaknya, insert event miliknya, buat permintaan izin.
- RLS aktif di semua tabel (lihat `DATABASE.md` §4).
- PIN orang tua di-hash (Argon2/bcrypt) + rate limit/lockout.

### 4.2 Transport & Penyimpanan
- TLS di semua jalur.
- Token di **Android Keystore**; `EncryptedSharedPreferences` untuk data sensitif lokal.
- Tidak mencatat PII di log/crash report.

### 4.3 Pembatasan Data per Tabel (contoh)
| Data | Disimpan | Tidak disimpan |
|---|---|---|
| Nama aplikasi | ✔ | — |
| Domain | ✔ | Path/URL lengkap |
| Durasi | ✔ | Isi layar |
| Pesan/chat | ✘ | — |
| Email akun orang tua | ✔ (hanya di `privacy_consents`, sebagai identitas pemberi persetujuan) | — |
| Lokasi | ✘ (fase 8 opsional) | — |

### 4.4 Kontrol Klien (Child Agent)
- Validasi `type` pada FCM; tolak pesan tidak dikenal.
- Token tidak pernah dicetak ke log.
- Endpoint mengembalikan 401 → agent menjadwalkan re-auth, tidak loop.

---

## 5. Hak Data (Data Subject Rights)

| Hak | Cara |
|---|---|
| Akses/Ekspor | Parent App → **Lainnya → Data anak → Ekspor data** (JSON; berkas disimpan ke tempat yang dipilih orang tua lewat pemilih berkas sistem). Edge Function `child-data` `GET` (`API.md` §6b). |
| Hapus | Parent App → **Lainnya → Data anak → Hapus permanen data anak** (permanen + cascade, satu transaksi lewat `delete_child_data()`; akun auth perangkat ikut dihapus). Edge Function `child-data` `DELETE`. |
| Retensi | Job harian hapus event > 30 hari |
| Persetujuan | Tercatat di server saat masuk/daftar (`privacy_consents`: versi kebijakan + `consented_at` jam server + email akun); bila pencatatan gagal, sesi dibatalkan sehingga aplikasi tidak bisa dipakai tanpa persetujuan tercatat. Riwayat bisa dilihat di tab Lainnya → **Privasi & persetujuan** |

Catatan jujur atas hak di atas:
- **Ekspor memotong event mentah di 2000 baris per jenis** (`events_truncated` dan
  `events_total` ikut ditulis di berkas) — cukup untuk berkas yang bisa dibuka HP,
  tetapi bukan salinan penuh bila anak sangat aktif.
- **`devices.fcm_token` tidak ikut diekspor** — itu kredensial push perangkat, bukan
  data tentang anak.
- **Baris yang sudah dihapus masih ada di cadangan mingguan** (`DATABASE.md` §9)
  sampai masa simpan cadangan habis; kebijakan retensi cadangan belum ditulis
  (`ROADMAP.md` celah 10).
- **Akun auth orang tua sendiri belum bisa dihapus** lewat aplikasi. Permintaan
  penghapusan akun sementara diajukan melalui GitHub Issues proyek
  (`https://github.com/aamsetiana/PendeteksiAktivitasAnak/issues`) — tanpa
  menuliskan kata sandi, token, atau data pribadi sensitif di issue publik.
- Teks lengkap mengenai hak subjek data, retensi, dan kontak pengendali data
  dapat dibaca di `PrivacyPolicyScreen` serta `docs/kebijakan-privasi.md`.

---

## 6. Respons Insiden
1. **Deteksi** (alert/CI/audit) → **kontainmen** (revoke token, cabut akses).
2. **Investigasi** via `audit_log`.
3. **Perbaikan** + uji regresi RLS.
4. **Dokumentasi** post-mortem (tanpa PII); perbarui kontrol ini.

---

## 7. Checklist Keamanan Rilis
- [ ] RLS teruji (keluarga A tak lihat B)
- [ ] Token perangkat tersimpan di Keystore
- [ ] Tidak ada secret di diff/log
- [ ] PIN hash + lockout
- [x] Persetujuan privasi tercatat di server (`privacy_consents`, `API.md` §6a) — *diverifikasi di Postgres lokal; belum diuji ke Supabase nyata (celah 1)*
- [x] Ekspor & hapus data berfungsi (Edge Function `child-data`, `API.md` §6b) — *diverifikasi di Postgres lokal + 26 unit test; belum diuji ke Supabase nyata (celah 1), dan ekspor memotong event di 2000 baris per jenis*
- [ ] Retensi berjalan
- [ ] Tidak ada SDK iklan/pelacak di Child Agent
