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

- Android Studio (versi terbaru) + JDK 17
- Akun Supabase (tier gratis) & Firebase (FCM)
- Perangkat/emulator Android 8.0+ (minSdk 26)
- Untuk Device Owner: HP baru/reset + kabel (uji via `adb`)

---

## Mulai cepat (rencana)

```bash
# 1. Clone
git clone <repo-url> && cd PendeteksiAktivitasAnak

# 2. Konfigurasi
cp local.properties.example local.properties   # isi SDK + kunci (jangan commit)
cp .env.example .env                           # Supabase/FCM (jangan commit)

# 3. Build
./gradlew assembleDebug

# 4. Test logika
./gradlew :core-policy:test
```

> Struktur modul `app-child`, `app-parent`, `core-policy`, `core-data`, `core-ui`, `supabase` — lihat `RANCANGAN.md` §6.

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
| [TESTING.md](TESTING.md) | Rencana uji & QA |
| [WORKFLOW.md](WORKFLOW.md) | Alur git, PR, rilis |
| [ROADMAP.md](ROADMAP.md) | Peta jalan & milestone |
| [CHANGELOG.md](CHANGELOG.md) | Riwayat perubahan |
| [TOOLING.md](TOOLING.md) | Agent skills terpasang (security-audit, impeccable, hallmark, ECC, graphify) |
| [AUTOMASI.md](AUTOMASI.md) | Cara otomatisasi skill berjalan (git hooks, `check.sh`, CI, release, backup) |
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

🚧 **Perencanaan / Fase 0** — fondasi repo, backend, dan CI.
Lihat [ROADMAP.md](ROADMAP.md) untuk progres.

---

## Lisensi & Catatan

Proyek pribadi/keluarga. Distribusi awal via APK. Google Play (opsional) memerlukan biaya pendaftaran satu kali US$25.

**Bukan stalkerware.** Dengan menggunakan proyek ini, Anda setuju untuk memberi tahu anak bahwa HP-nya dilindungi dan tidak menggunakan alat ini untuk menyadap isi komunikasi.
