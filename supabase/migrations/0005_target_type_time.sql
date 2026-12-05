-- 0005_target_type_time.sql — Tambah jenis target `time`.
--
-- **Mengapa:** tombol "Minta tambahan waktu" di launcher anak meminta tambahan
-- waktu bermain, bukan aplikasi tertentu. Sebelumnya permintaan itu dikirim dengan
-- `target_type = 'app'` dan `target = 'waktu-bermain'`. Bila orang tua menyetujui,
-- server menulis baris `app_rules` berisi `package_name = 'waktu-bermain'` — baris
-- yang tidak pernah cocok dengan paket mana pun, dan membuat daftar aturan berisi
-- entri palsu. Jenis target yang benar membuat permintaan itu tidak pernah
-- diperlakukan sebagai aplikasi.
--
-- Migrasi ini hanya melonggarkan constraint; data lama yang sudah terlanjur
-- `target_type = 'app'` dengan target bukan nama paket dibiarkan (tidak dihapus),
-- tetapi tidak lagi dibuat baru.

alter table access_requests
    drop constraint if exists access_requests_target_type_check;

alter table access_requests
    add constraint access_requests_target_type_check
    check (target_type in ('app', 'domain', 'time'));

comment on column access_requests.target_type is
    'app = aplikasi tertentu, domain = situs, time = tambahan waktu bermain';
