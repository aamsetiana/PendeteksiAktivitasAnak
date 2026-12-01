# desain/ — Aset Desain "Penjaga Anak"

Folder ini berisi sumber desain dan pratinjau PNG. **Panduan resminya ada di `../DESIGN.md`.**

| Berkas | Isi |
|---|---|
| `penjaga-anak-ui.figcraft` | Berkas desain lengkap (7 halaman) — buka dengan [FigCraft](https://github.com/storytold/figcraft) |
| `galeri-layar.png` | Semua 11 layar dalam satu gambar (untuk peninjauan cepat) |
| `ui/*.png` | 11 pratinjau layar, skala 2× |
| `ui-svg/*.svg` | Vektor dengan **teks hidup** — untuk Figma/Penpot/web |
| `figma/` | Ekspor `.fig` (Figma) & `.penpot` (Penpot) + panduan — lihat `figma/README.md` |

## Halaman di berkas FigCraft

1. **01 · Fondasi & Token** — palet M3 cerah/gelap, skala tipografi, skala radius
2. **02 · Komponen** — tombol, input, navigasi, switch, chip, banner status
3. **03 · Layar Orang Tua** — Beranda, Aplikasi, Jadwal, Lainnya, + Beranda mode gelap
4. **04 · Layar Anak** — Blokir, Menunggu izin, Launcher
5. **05 · Alur & Prototipe** — peta alur dengan rujukan FR (PRD.md)
6. **06 · Onboarding & Auth** — Masuk, Pairing, Wizard izin
7. **07 · Galeri** — semua 11 layar dalam satu papan

Variabel desain: koleksi **“M3 · Penjaga Anak”** dengan mode **Cerah** dan **Gelap**
(65 variabel: warna, radius, jarak, ukuran font).

## Cara memakai ulang

**Melihat/mengubah desain**
```bash
open -a FigCraft desain/penjaga-anak-ui.figcraft
```

**Menambah layar lewat agent (MCP)** — sesi agent sudah terhubung ke FigCraft headless.
Ruang kerja MCP dibatasi ke `~/.local/figcraft-workspace/`, jadi ekspor dulu ke sana,
lalu salin ke folder ini.

**Mengekspor ulang PNG dan SVG**

```bash
# di sesi agent, minta:
#   "ekspor ulang semua layar ke ~/.local/figcraft-workspace/ekspor"
cp ~/.local/figcraft-workspace/ekspor/*.png desain/ui/
# SVG wajib memakai svgOutlineText: false agar teks tetap <text>, bukan kurva:
for f in ~/.local/figcraft-workspace/ekspor/svg/*-teks.svg; do
  cp "$f" "desain/ui-svg/$(basename "$f" -teks.svg).svg"
done
```

> ⚠️ **Ekspor SVG harus `svgOutlineText: false`.** Bawaannya `true` — teks diubah jadi
> `<path>` sehingga tidak bisa diedit di Figma/Penpot (berkas jadi 1,2 MB vs 156 KB).

**Ekspor ke aset Android** — FigCraft mendukung `format: "xml"` (Android Vector Drawable),
siap dipakai sebagai `core-ui/src/main/res/drawable/*.xml`.

## Sinkronisasi dengan kode

Token warna di berkas desain == token di `core-ui/.../theme/Color.kt`.
Bila mengubah warna, ubah **keduanya**, lalu jalankan test kontras:

```bash
./gradlew :core-ui:testDebugUnitTest
```

Test `ColorContrastTest` gagal bila ada pasangan teks/latar di bawah 4.5:1 (WCAG AA).

## Catatan keamanan

- Berkas `.figcraft` **tidak** berisi data pengguna — hanya mockup dengan nama contoh.
- Jangan menempelkan tangkapan layar asli berisi data keluarga nyata.
