# ADR-008: Tanpa SDK Iklan/Pelacak di Child Agent

- Status: Accepted
- Tanggal: 2026-01-01

## Konteks
Child Agent berjalan di HP anak dan mengumpulkan data aktivitas.

## Keputusan
Tidak ada SDK iklan, analitik pihak ketiga, atau pelacak perilaku. Hanya Crashlytics untuk stabilitas (tanpa event perilaku).

## Alasan
- Privasi anak & kepercayaan orang tua.
- Mengurangi risiko kebocoran data & kepatuhan UU PDP.

## Konsekuensi
- Analitik produk harus minimal & agregat di server sendiri.
- Tidak bisa memakai SDK monetisasi.
