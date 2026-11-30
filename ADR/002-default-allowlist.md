# ADR-002: Default Allowlist

- Status: Accepted
- Tanggal: 2026-01-01

## Konteks
Perlu menentukan perilaku default untuk aplikasi/situs yang belum diatur.

## Keputusan
Default **allowlist**: semua terblokir; orang tua membuka yang diizinkan. Profil `sd_awal` = BLOCK; `sd_akhir` = sesuai kategori.

## Alasan
- Lebih aman untuk anak SD.
- Lebih mudah dijelaskan ("belum diizinkan" vs "diblokir").
- Mengurangi risiko konten tak dikenal.

## Konsekuensi
- Onboarding penting: tanpa aturan awal, banyak hal tidak bisa diakses.
- UX harus memudahkan penemuan aplikasi populer.
