# ROADMAP.md — Peta Jalan Bertahap

> Rujukan: `RANCANGAN.md` §8, `PRD.md` §10. Detail estimasi & DoD lihat `RANCANGAN.md`.

---

## Ringkasan Fase

| Fase | Nama | Hasil Utama | Estimasi |
|---|---|---|---|
| 0 | Fondasi | Repo, Supabase, skema + RLS, Auth, CI | 1–2 minggu |
| 1 | Pairing & Pantau | Pairing, foreground service, UsageStats, event, dashboard dasar | 4–6 minggu |
| 2 | Kontrol Aplikasi | PolicyEngine, blokir, sinkron aturan | 4–6 minggu |
| 3 | Izin & Jadwal | Minta izin, grant, jadwal, batas waktu | 3–5 minggu |
| 4 | Filter Web | VPN DNS, blocklist, SafeSearch | 5–7 minggu |
| 5 | Proteksi | Device Admin, layar PIN, tamper, heartbeat | 3–5 minggu |
| 6 | Launcher & Device Owner | Kid Launcher, mode Device Owner | 4–6 minggu |
| 7 | Uji & Pilot | Matriks HP, baterai, pilot keluarga | 3–4 minggu |
| 8 | Opsional | Play Store, lokasi, laporan mingguan, web/iOS | sesuai kebutuhan |

**Total:** ~6–9 bulan (1 dev) atau 4–6 bulan (2 dev). **Fase 0–3 = MVP pilot.**

---

## Milestone Rilis

| Milestone | Isi | Gate |
|---|---|---|
| **M1 — MVP pilot** | FR-01..07, FR-11, FR-12 | Checklist rilis APK lulus (dasar) |
| **M2 — Beta keluarga** | + FR-08, FR-09, FR-10 | Uji tamper + baterai lulus |
| **M3 — Rilis lengkap** | + FR-13, FR-14, Device Owner | Matriks 5 merek lulus |
| **M4 — Pasca rilis** | Play Store, lokasi opsional, web/iOS | Persetujuan PO |

---

## Kriteria Selesai per Fase

### Fase 0 — Fondasi
- [ ] Struktur repo multi-modul
- [ ] Migrasi + RLS Supabase teruji
- [ ] Auth orang tua jalan
- [ ] CI (lint/test/build) hijau
- [ ] Dokumen (PRD, API, DATABASE, dll.) tersedia

### Fase 1 — Pairing & Pantau
- [ ] Pairing + token perangkat
- [ ] Foreground service & reboot restore
- [ ] UsageStats → event < 5 menit (online)
- [ ] Dashboard dasar menampilkan durasi
- [x] Layar Beranda orang tua (kerangka + data `/reports/daily` & `/access-requests`)
- [x] Launcher anak: grid ikon asli + saringan allowlist (`PolicyEngine`)
- [x] Pemakaian harian lokal (`daily_usage`) + kartu "Sisa waktu bermain"
- [x] Tombol minta tambahan waktu → `POST /access-requests`

> Yang sudah tercentang adalah **kerangka nyata dengan data asli**, bukan fitur penuh:
> allowlist awal masih `STARTER_ALLOWLIST` (onboarding belum ada), batas harian masih
> nilai bawaan, dan pemakaian baru dihitung dari laporan manual — belum dari UsageStats.

### Fase 2 — Kontrol Aplikasi
- [x] PolicyEngine + unit test ≥ 90% *(22 test, cakupan 93,2%)*
- [x] Tab Aplikasi orang tua: izin/blokir per aplikasi (`PUT /policy/app-rules`)
- [x] Perangkat anak menarik `/policy` dan memakai aturannya *(diverifikasi di emulator:
      ubah aturan di server → aplikasi di HP anak berubah tanpa membuka ulang app)*
- [x] Offline tetap menegakkan snapshot terakhir *(Room `policy_snapshot`)*
- [ ] Aturan aplikasi berlaku < 10 detik (online) — saat ini berlaku pada resume
- [ ] Layar blokir ramah anak

> **Celah yang masih terbuka:**
> 1. **Belum ada layar masuk orang tua** — `SessionStore` terenkripsi dan
>    `AuthInterceptor` mengirim token, tetapi belum ada UI yang mengisi token dari
>    Supabase Auth. Token saat ini hanya terisi lewat alat verifikasi.
> 2. **Belum ada UI pairing di app anak** — `pair-redeem` sudah ada di backend dan
>    `DeviceSessionStore` sudah menyimpan token, tetapi belum ada layar untuk
>    memasukkan 6 digit kode. Tanpa itu, pairing harus lewat alat verifikasi.
> 3. **Belum ada UI buat kode pairing di app orang tua** (`pair-create`).
> 4. Endpoint backend lengkap tetapi **belum di-deploy/diuji** ke Supabase nyata;
>    verifikasi memakai server tiruan + pemeriksaan sintaks Edge Function.
> 5. Perubahan aturan baru berlaku saat launcher kembali aktif, belum ada push
>    (< 10 detik). Butuh FCM atau polling periodik.

### Fase 3 — Izin & Jadwal
- [ ] Permintaan izin end-to-end
- [ ] Grant kedaluwarsa otomatis
- [ ] Jadwal lintas tengah malam benar
- [ ] Batas harian & reset

### Fase 4 — Filter Web
- [ ] VPN DNS lokal + blocklist
- [ ] SafeSearch
- [ ] Allow/block domain
- [ ] Deteksi VPN revoke

### Fase 5 — Proteksi
- [ ] Device Admin + layar PIN + lockout
- [ ] Semua jalur tamper memicu alert
- [ ] Heartbeat + deteksi offline di server

### Fase 6 — Launcher & Device Owner
- [ ] Kid Launcher
- [ ] Device Owner: blokir uninstall/reset/safe mode
- [ ] `setPackagesSuspended`

### Fase 7 — Uji & Pilot
- [ ] Matriks 5 merek
- [ ] Baterai < 5%/24 jam
- [ ] Pilot 3–5 keluarga
- [ ] Privasi & persetujuan lengkap

---

## Backlog (di luar fase, ide belum diputuskan)
- Laporan mingguan sebagai email/PDF.
- Mode "keluarga besar" (kakek/nenek sebagai pengawas kedua).
- Rekomendasi aturan berbasis usia.
- Web dashboard orang tua.

> Ide backlog **tidak** dikerjakan sampai masuk fase dan mendapat persetujuan PO.
