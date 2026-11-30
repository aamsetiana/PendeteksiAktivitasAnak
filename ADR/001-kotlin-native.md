# ADR-001: Kotlin Native, bukan Flutter

- Status: Accepted
- Tanggal: 2026-01-01

## Konteks
Fitur inti bergantung pada API Android yang dalam: Accessibility, `VpnService`, DeviceAdmin/DeviceOwner, `UsageStats`, WorkManager, foreground service.

## Keputusan
Gunakan Kotlin + Jetpack Compose untuk kedua aplikasi. Tidak memakai Flutter.

## Alasan
- Semua fitur kritis adalah API native; bridging lintas framework menambah kerumitan & risiko bug.
- Satu bahasa untuk dua app + modul inti.
- Dukungan Compose untuk UI modern & aksesibilitas.

## Konsekuensi
- Versi iOS/web memerlukan kerja ulang (ditunda ke fase 8).
- Tim harus nyaman dengan ekosistem Android/JVM.
