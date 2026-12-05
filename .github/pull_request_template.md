## Ringkasan
<!-- 1–3 baris: apa yang berubah dan mengapa. Bukan daftar file. -->

## Rujukan
<!-- RANCANGAN §x / PRD FR-y / Issue #z -->

## Perubahan
<!-- path — alasan. Sebutkan file baru dan yang diubah. -->

## Cara uji
<!-- Langkah yang bisa dijalankan orang lain, bukan "sudah saya coba". -->
1.
2.

## Dampak kontrak
<!-- API/skema/PRD/dependensi berubah? Dokumen mana yang diperbarui? Tulis "tidak ada". -->

## Checklist
- [ ] Ruang lingkup sama dengan issue yang disetujui (tidak ada perubahan "sekalian")
- [ ] `./automasi/check.sh` LULUS di mesin sendiri
- [ ] Test baru ada untuk logika baru, dan **terbukti gagal** bila perbaikan dicabut
- [ ] Tidak ada data mock/contoh yang tampil sebagai data nyata (Larangan L8)
- [ ] Tidak ada klaim kemampuan yang belum ada (Larangan L8)
- [ ] Tidak menyentuh file wilayah pemilik (lihat `KOLABORASI.md` §3)
- [ ] Komentar menjelaskan **mengapa**, bukan mengulang kode
- [ ] State direset saat profil hilang / keluar (bila menyentuh ViewModel)

> PR tanpa bagian **Cara uji** yang bisa dijalankan orang lain akan dikembalikan
> tanpa dibaca isinya.
