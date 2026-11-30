# ADR-006: Waktu Tepercaya = elapsedRealtime + Waktu Server

- Status: Accepted
- Tanggal: 2026-01-01

## Konteks
Anak dapat mengubah jam sistem untuk melewati jadwal.

## Keputusan
Deteksi perubahan jam (`ACTION_TIME_CHANGED`), hitung selisih dengan `elapsedRealtime` dan waktu server (dari respons API/heartbeat). Jadwal dievaluasi memakai waktu tepercaya.

## Alasan
- `elapsedRealtime` tidak mudah dimanipulasi lewat setelan jam.
- Sinkronisasi server sebagai acuan.

## Konsekuensi
- Perlu penyimpanan offset & penanganan jam mundur/maju ekstrem → fail-safe BLOCK.
- Saat offline lama, gunakan offset terakhir + elapsedRealtime.
