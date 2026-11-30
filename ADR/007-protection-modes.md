# ADR-007: Dua Mode Proteksi (Standar & Device Owner)

- Status: Accepted
- Tanggal: 2026-01-01

## Konteks
Sebagian besar HP anak sudah dipakai (tidak bisa direset) → tidak bisa Device Owner penuh.

## Keputusan
- **Mode Standar:** Device Admin + Accessibility + overlay + launcher.
- **Mode Device Owner:** provisioning QR/adb; `setUninstallBlocked`, `setPackagesSuspended`, `DISALLOW_FACTORY_RESET/SAFE_BOOT`, always-on VPN.

## Alasan
- Realitas perangkat: mayoritas sudah dipakai.
- Memberi jalur peningkatan keamanan bagi HP baru.

## Konsekuensi
- Dua jalur kode & uji.
- Perlu onboarding yang menjelaskan perbedaan ke orang tua.
