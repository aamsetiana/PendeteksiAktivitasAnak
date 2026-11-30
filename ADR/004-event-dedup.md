# ADR-004: Dedup Event via event_id

- Status: Accepted
- Tanggal: 2026-01-01

## Konteks
Pengiriman batch event bisa terkirim ulang (retry) setelah gagal/putus jaringan.

## Keputusan
Setiap event punya `event_id` (UUID) yang dibuat di klien. Server memakai `on conflict do nothing` dengan indeks unik `(event_id, ts)`.

## Alasan
- Delivery at-least-once aman secara data.
- Mengembalikan `duplicates` membantu observabilitas.

## Konsekuensi
- Sedikit biaya penyimpanan indeks.
- Klien wajib menjaga `event_id` stabil selama retry.
