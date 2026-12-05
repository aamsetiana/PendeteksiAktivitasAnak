# DESIGN.md — Sistem Desain "Penjaga Anak"

Sumber kebenaran visual proyek ini. Semua layar Compose **wajib** mengikuti token di sini.

| Format | Berkas | Teks dapat diedit? |
|---|---|---|
| Berkas desain asli | `desain/penjaga-anak-ui.figcraft` (FigCraft) | ✅ |
| Penpot 2.x | `desain/figma/penjaga-anak-ui-penpot.zip` | ✅ |
| Figma `.fig` | `desain/figma/penjaga-anak-ui.fig` | ✅ |
| SVG | `desain/ui-svg/*.svg` | ✅ (`<text>`, bukan kurva) |
| Pratinjau PNG | `desain/ui/*.png` | — (gambar) |

Token kode: `core-ui/.../theme/Color.kt`. Cara membuka di Figma/Penpot: `desain/figma/README.md`.

> Prinsip: **tenang, ramah anak, tidak menghakimi**. Bahasa positif (“minta izin”,
> bukan “dilarang”), target sentuh besar, kontras tinggi, tanpa animasi berlebihan.

---

## 1. Palet Material You 3

Persona warna: **hijau-tenang** — rasa aman dan alami, bukan pengawasan yang dingin.
Setiap pasangan teks/latar sudah lolos **WCAG AA (≥ 4.5:1)** — diverifikasi dengan
`design.audit` FigCraft (skor 100 di seluruh halaman).

| Peran | Cerah | Gelap | Pemakaian |
|---|---|---|---|
| `primary` | `#2E6B4F` | `#8FD6B0` | Tombol utama, ikon aktif |
| `onPrimary` | `#FFFFFF` | `#003822` | Teks di atas primary |
| `primaryContainer` | `#B4F1CE` | `#0F4F35` | Kartu status “terlindungi”, pill nav aktif |
| `onPrimaryContainer` | `#00210F` | `#B4F1CE` | Teks di atas primaryContainer |
| `secondary` | `#4E6355` | `#B6CCBB` | Tombol sekunder |
| `secondaryContainer` | `#D0E8D7` | `#374B3E` | Chip, tombol tersier |
| `tertiary` | `#3A6470` | `#A2CDDB` | Aksen informasi |
| `error` | `#BA1A1A` | `#FFB4AB` | Validasi, peringatan kritis |
| `errorContainer` | `#FFDAD6` | `#93000A` | Banner pencabutan izin |
| `surface` | `#F6FBF5` | `#0F1511` | Latar layar |
| `surfaceContainer` | `#EAEFEA` | `#1B211D` | Kartu |
| `surfaceContainerHigh` | `#E4EAE5` | `#252B27` | Nav bar, sheet |
| `onSurface` | `#171D19` | `#DFE4DF` | Teks utama |
| `onSurfaceVariant` | `#404943` | `#BEC9C0` | Teks pendukung |
| `outline` | `#5F6862` | `#88938B` | Garis input, ikon pasif |
| `outlineVariant` | `#BFC9C1` | `#3F4943` | Garis pemisah |

**Warna status** (di luar peran inti M3):

| Nama | Cerah | Gelap | Arti |
|---|---|---|---|
| `success` | `#1C6B3F` | `#7FD9A4` | Aman / diizinkan |
| `warning` | `#8A5A00` | `#F5C36B` | Mendekati batas, perlu perhatian |
| `locked` | `#8C2F39` | `#FFB3B8` | Diblokir / terkunci |

> ⚠️ **Catatan kontras.** `outline` versi awal `#707972` **gagal** AA pada latar
> `surfaceContainer` (3.86:1). Sudah diganti `#5F6862`. Jangan kembalikan.
> Ikon berwarna pihak ketiga (WhatsApp `#25A366`, Instagram `#1877F2`,
> Kalkulator `#0F9D58`) juga digelapkan menjadi `#1B7A4B`, `#1259B8`, `#0B7A44`
> agar glyph putih di atasnya lolos AA.

---

## 2. Tipografi

Skala Material 3, ukuran dalam `sp`. Font sistem (Roboto) — tidak menambah aset.

| Peran | Ukuran | Berat | Pemakaian |
|---|---|---|---|
| Display Large | 45 | 700 | Judul sampul / halaman docs |
| Headline Large | 32 | 700 | Judul layar auth |
| Headline Medium | 28 | 700 | Judul layar blokir |
| Headline Small | 24 | 700 | Judul bagian |
| Title Large | 22 | 600 | Judul kartu, app bar |
| Title Medium | 16 | 600 | Nama aplikasi di daftar |
| Body Large | 16 | 400 | Isi utama (anak: **jangan kurang dari 16**) |
| Body Medium | 14 | 400 | Isi pendukung |
| Body Small | 12 | 400 | Metadata |
| Label Large | 14 | 600 | Teks tombol |
| Label Medium | 12 | 600 | Tab, chip |
| Label Small | 11 | 600 | Badge, keterangan |

**Aturan ramah anak:** teks penjelasan ≥ 15 sp, tinggi baris ≥ 1.4, kalimat ≤ 12 kata.

---

## 3. Bentuk & Jarak

- **Radius:** `xs 4` · `sm 8` · `md 12` · `lg 16` · `xl 28` · `full 999`
  - Input: `sm 8` · Kartu: `lg 16` / `xl 20–24` · Tombol & chip: `full`
  - Phone frame docs: `40`
- **Skala jarak:** 4 · 8 · 12 · 16 · 24 · 32 · 48
- **Padding layar:** 24 horizontal (kiri-kanan)
- **Target sentuh minimum:** 48×48 dp
- **Ukuran layar acuan:** 412×892 (Android tipikal)

---

## 4. Komponen

| Komponen | Aturan |
|---|---|
| **Tombol utama** | `primary` + `onPrimary`, radius full, tinggi 48–56, padding h 28 |
| **Tombol sekunder** | `secondary` atau `secondaryContainer` |
| **Tombol outline** | stroke `outline` 1dp, teks `primary` |
| **Tombol teks** | teks `primary`, tanpa latar |
| **FAB** | `primaryContainer`, radius 16, 56×56 |
| **Chip** | `secondaryContainer`, radius 8, teks 12sp/600 |
| **Kartu** | `surface` (cerah: `#FFFFFF`), radius 16–20, padding 16–20 |
| **Banner status** | radius 12, ikon + judul 14/700 + isi 11/400 |
| **Input** | stroke `outline` 1dp, radius 8, label 11/600 di atas |
| **Input galat** | stroke `error`, label + pesan bantu `error` |
| **Switch** | track `primary`/`outlineVariant`, thumb putih, 44×26 |
| **Nav bawah** | `surfaceContainer`, radius 24, 4 item, pill aktif `primaryContainer` |
| **Badge** | radius full, teks 11/600 |

---

## 5. Layar yang Tersedia

| # | Layar | FR | Berkas PNG |
|---|---|---|---|
| 1 | Orang tua · Beranda | FR-04 | `orangtua-beranda.png` |
| 2 | Orang tua · Aturan aplikasi | FR-05 | `orangtua-aplikasi.png` |
| 3 | Orang tua · Jadwal & batas | FR-08/09 | `orangtua-jadwal.png` |
| 4 | Orang tua · Lainnya (privasi) | FR-15 | `orangtua-lainnya.png` |
| 5 | Orang tua · Beranda **gelap** | FR-04 | `orangtua-beranda-gelap.png` |
| 6 | Anak · Layar blokir | FR-06 | `anak-blokir.png` |
| 7 | Anak · Menunggu izin | FR-07 | `anak-menunggu-izin.png` |
| 8 | Anak · Launcher | FR-13 | `anak-launcher.png` |
| 9 | Auth · Masuk / daftar | FR-01 | `auth-masuk.png` |
| 10 | Auth · Pairing kode/QR | FR-02 | `auth-pairing.png` |
| 11 | Onboarding · Wizard izin | FR-03 | `onboarding-izin.png` |

Halaman ringkasan alur & pemetaan FR ada di FigCraft: **“05 · Alur & Prototipe”**.
Galeri semua layar: **`desain/galeri-layar.png`**.

### Catatan tata letak (pelajaran dari peninjauan visual)

1. **Nav bar bawah wajib menempel di dasar layar.** Pola yang dipakai: bungkus semua konten
   di atas nav bar dalam satu frame `isi` dengan `sizingV: fill`, lalu letakkan `navBar`
   sesudahnya. Tanpa ini nav bar "menggantung" di tengah dan menyisakan ruang kosong besar.
2. **Layar tanpa nav bar** (auth, onboarding, blokir, menunggu izin) boleh mengalir dari atas —
   ruang kosong di bawah adalah wajar, bukan bug.
3. **Launcher anak** harus mengisi layar: sisa waktu + tombol “Minta tambahan waktu” (FR-07),
   bukan hanya grid aplikasi.

### 5.1 Pemetaan ke Compose

| Aturan desain | Implementasi Compose |
|---|---|
| Nav bar menempel di dasar | `Scaffold(bottomBar = { PenjagaNavBar(...) })`, **jangan** ditaruh di dalam kolom isi |
| Jangan menggulir dua kali | Isi tab sudah menggulir sendiri → jangan bungkus lagi dengan `Column(verticalScroll)` (menyebabkan `IllegalStateException`) |
| Label tidak tertutup garis navigasi sistem | `PenjagaNavBar` sudah memakai `windowInsetsPadding(WindowInsets.navigationBars)` |
| Status bukan warna saja | `StatusBanner`/`PenjagaChip` selalu berisi ikon dan/atau teks |
| Keadaan kosong tampil apa adanya | Pakai `EmptyState`, **bukan** angka contoh (Larangan L8) |

---

## 6. Aturan Keras Desain

1. **Jangan** menambah warna di luar palet tanpa menghitung kontras (≥ 4.5:1 untuk teks).
2. **Jangan** memakai warna saja untuk menyampaikan status — sertakan ikon atau teks
   (ramah buta warna).
3. **Jangan** memakai bahasa yang menyalahkan anak (“kamu nakal”). Pakai sebab-akibat
   (“waktu bermain habis”) + jalan keluar (“minta izin”).
4. Layar blokir **wajib** punya tombol keluar ke Home (FR-06 AC3).
5. Layar anak **tidak** menampilkan iklan, notifikasi pihak ketiga, atau tautan keluar
   ke web.
6. Semua teks UI berbahasa Indonesia, sapaan “Anda” untuk orang tua dan “kamu/Anda”
   untuk anak secara konsisten.
