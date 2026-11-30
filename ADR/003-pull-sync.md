# ADR-003: Sinkronisasi Pull-based dengan FCM sebagai Notifikasi

- Status: Accepted
- Tanggal: 2026-01-01

## Konteks
Aturan harus diterapkan di HP anak dan tetap berfungsi offline. FCM tidak selalu sampai.

## Keputusan
Server menyimpan snapshot aturan ber-versi. FCM hanya memberi sinyal "ada versi baru"; agent menarik `/policy?since=N`. Heartbeat periodik menjadi cadangan bila push gagal.

## Alasan
- Payload kecil → hemat kuota & andal.
- Tahan FCM gagal (polling via heartbeat).
- Offline-capable: snapshot lokal.

## Konsekuensi
- Perlu penanganan versi & idempotensi.
- Sinkronisasi "near real-time" bergantung pada latensi FCM (< 10 detik target online).
