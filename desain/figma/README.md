# desain/figma/ — Membuka Desain di Figma & Penpot

Mockup **bukan gambar mati**. Isinya node, teks, warna, dan auto-layout yang bisa
diedit. Ada tiga jalur ekspor, dengan tingkat kesetiaan berbeda — pilih sesuai kebutuhan.

| Berkas | Format | Untuk | Teks | Kesetiaan |
|---|---|---|---|---|
| `../penjaga-anak-ui.figcraft` | FigCraft (zip + `document.json`) | Alat asal, edit di FigCraft | ✅ teks | — |
| `penjaga-anak-ui-penpot.zip` | Penpot 2.x (`penpot/export-files` v1) | **Lanjut mengedit (disarankan)** | ✅ teks (678 node) | ⭐⭐⭐⭐⭐ |
| `penjaga-anak-ui.fig` | Figma `.fig` (kiwi v101) | Membuka di Figma desktop | ✅ teks | ⭐⭐⭐⭐ |
| `../ui/*.svg` (bila perlu) | SVG | Impor cepat ke Figma | ❌ jadi kurva | ⭐⭐⭐ |

---

## 1. Penpot — jalur paling utuh (gratis, tanpa akun bayar)

File `penjaga-anak-ui-penpot.zip` adalah arsip **Penpot 2.x native**. Di dalamnya:

- 678 node teks **tetap teks hidup** (`fontFamily: "Inter"`, `fontSize`, `fontWeight`)
- auto-layout (`layoutFlexDir`, `layoutGap`, `layoutPadding`) terbawa
- warna isi (`fillColor`) dan radius ikut

**Cara membuka:**
1. Daftar gratis di <https://penpot.app> (atau jalankan sendiri: `docker compose` dari repo Penpot)
2. Buat proyek baru → **Impor file** → pilih `penjaga-anak-ui-penpot.zip`
3. Semua halaman (Fondasi, Komponen, Layar Orang Tua, Layar Anak, Alur, Onboarding, Galeri) muncul sebagai halaman Penpot

Penpot adalah alternatif Figma yang open-source (MPL-2.0). Cocok dengan prinsip proyek
ini: tanpa biaya, tanpa vendor lock-in.

---

## 2. Figma — via berkas `.fig`

`penjaga-anak-ui.fig` memakai format biner resmi Figma (`fig-kiwi`, versi 101).
Ekspor ini **sudah diuji bolak-balik**: berkas dibuka kembali dengan FigCraft dan
menghasilkan **8 halaman, 1365 layer, tanpa warning**, dengan teks tetap `TEXT`
(mis. `"Halo, Bu Aam"` 22 px), bukan kurva.

**Cara membuka:**
1. Buka <https://figma.com/files> di browser (atau aplikasi Figma desktop)
2. **Import file** → pilih `penjaga-anak-ui.fig`
3. Desain muncul sebagai dokumen Figma yang bisa diedit langsung

> ⚠️ **Catatan jujur.** Ekspor `.fig` dari FigCraft ditandai *experimental* oleh
> pembuatnya ("other apps may not open every file"). Uji saya lulus, tetapi:
> - **Font**: FigCraft memakai font sistem/Inter. Bila Figma tidak punya Inter,
>   teks akan diganti font default (tata letak masih benar).
> - **Variabel**: token warna (`M3 · Penjaga Anak`) tidak selalu terbawa sebagai
>   Figma Variables — warna tertanam sebagai isi langsung.
> - **Efek/bayangan** dan prototipe interaktif tidak diekspor.
>
> Bila impor `.fig` gagal di versi Figma Anda, pakai **Penpot** atau jalur SVG di bawah.

## 3. SVG — impor paling universal

SVG bisa diimpor Figma lewat *Place image* / drag-and-drop, dan pendekatannya
paling tahan versi. Kekurangannya: **teks berubah jadi `<path>` (kurva)**, jadi
tidak bisa diedit sebagai teks. Cocok untuk memindahkan bentuk, bukan untuk melanjutkan desain.

Untuk membuatnya:

```bash
# di sesi agent, minta:
#   "ekspor tiap layar sebagai SVG ke ~/.local/figcraft-workspace/ekspor"
```

---

## Sumber Kebenaran Tetap FigCraft

Berkas di folder ini adalah **turunan**. Bila akan mengubah desain, ubah di
`../penjaga-anak-ui.figcraft`, lalu ekspor ulang agar semua versi sinkron.
Panduan desain (palet, tipografi, aturan) ada di **`../../DESIGN.md`**.
