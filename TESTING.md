# TESTING.md — Rencana Pengujian & QA

> Rujukan: `RANCANGAN.md` §11, `PRD.md` §6. Tujuan: memastikan aturan benar, proteksi tahan bypass, dan data aman.

---

## 1. Prinsip Pengujian

1. **`core-policy` harus 100% deterministik** — tanpa Android, waktu di-inject.
2. **Setiap `ReasonCode` punya minimal satu test.**
3. **Uji perilaku, bukan implementasi.** Fokus pada "apa yang terjadi", bukan "fungsi mana yang dipanggil".
4. **Keamanan diuji di level SQL** (RLS), bukan hanya di app.
5. **Tamper & baterai adalah uji wajib** sebelum rilis.

---

## 2. Piramida Pengujian

| Lapis | Jumlah relatif | Alat | Contoh |
|---|---|---|---|
| Unit | Banyak | JUnit, MockK, Turbine | PolicyEngine, repository, dedup |
| Integrasi | Sedang | Room test, MockWebServer | SyncWorker, kontrak API |
| UI | Sedang | Compose UI Test | Onboarding, layar blokir |
| E2E | Sedikit | Emulator + HP fisik | Pairing → event → aturan → grant |

---

## 3. Matriks Uji per Fitur

| FR | Jenis uji | Skenario kunci |
|---|---|---|
| FR-01 | Unit + UI | Persetujuan tercatat; tidak bisa lanjut tanpa setuju |
| FR-02 | Integrasi + E2E | Kode sekali pakai; kedaluwarsa; token terbatas |
| FR-03 | E2E | Wizard izin; onboarding per merek |
| FR-04 | Integrasi | Event sampai; dedup; offline lalu sinkron |
| FR-05 | Unit (policy) + E2E | Ubah aturan berlaku; offline tetap menegakkan |
| FR-06 | UI | Layar blokir muncul; alasan benar; kembali ke Home |
| FR-07 | Unit + E2E | Grant kedaluwarsa; auto-expire request |
| FR-08 | Unit (policy) | Lintas tengah malam; hari spesifik; `lock_all` vs `allow_only` |
| FR-09 | Unit (policy) | Batas harian; reset harian; zona waktu |
| FR-10 | Integrasi | Domain blok; SafeSearch; VPN revoke → peringatan |
| FR-11 | Manual terstruktur | Uninstall terblokir; layar PIN; Device Owner |
| FR-12 | Manual + integrasi | Semua jalur tamper → alert |
| FR-13 | UI | Hanya app diizinkan tampil |
| FR-14 | Integrasi | Agregat harian benar |
| FR-15 | Integrasi + SQL | Ekspor, hapus data, retensi |

---

## 4. Uji `core-policy` (prioritas tertinggi)

**Kasus wajib:**
- Allowlist darurat selalu menang.
- Jadwal `lock_all` menang atas `allow_only` saat tumpang tindih.
- Jadwal 21.00–06.00 dihitung lintas hari dengan benar.
- Grant aktif menang atas kategori terblokir.
- Batas harian tepat di ambang (== limit) → BLOCK.
- Default `sd_awal` = BLOCK; `sd_akhir` = sesuai kategori.
- Jam mundur (clock skew) tidak membuka akses.
- Input tidak dikenal → **fail-safe BLOCK** + `ReasonCode.UNKNOWN`.

**Contoh struktur test:**
```kotlin
@Test fun `grant menang atas kategori terblokir`() {
    val input = policyInput(
        target = "com.game.x",
        category = "games",
        rules = rulesWith(categoryBlocked = "games"),
        grants = listOf(grant("com.game.x", expiresIn = 30.minutes))
    )
    val result = PolicyEngine().evaluate(input)
    assertEquals(Decision.ALLOW, result.decision)
    assertEquals(ReasonCode.TIME_GRANT, result.reason)
}
```

---

## 5. Uji Keamanan (RLS & Token)

| Uji | Harapan |
|---|---|
| Orang tua A query data keluarga B | 0 baris |
| Device insert event milik device lain | ditolak (RLS) |
| Device menulis aturan | ditolak |
| Device membaca aturan anak lain | ditolak |
| Token dicabut (`revoked_at`) | 401 |
| Redeem kode kedaluwarsa / salah > 5x | ditolak + lockout |

---

## 6. Uji Tamper (manual terstruktur)

| Langkah | Ekspektasi |
|---|---|
| Cabut Usage Access | alert + `protection_ok=false` |
| Cabut Accessibility | alert + layar kunci |
| Matikan VPN manual | `onRevoke` → alert |
| Nonaktifkan Device Admin | alert + coba pulihkan |
| Ubah jam sistem | pakai waktu tepercaya + alert |
| Matikan HP > 45 mnt | server tandai offline + alert |
| Uninstall (Standar) | diblokir |
| Uninstall (Device Owner) | diblokir sistem |
| Factory reset (Device Owner) | ditolak sistem |

---

## 7. Matriks Perangkat

Minimal satu per merek: **Xiaomi (MIUI), Oppo (ColorOS), Vivo (Funtouch), Samsung (One UI), Huawei (EMUI)**.
Uji: berpindah app, reboot, low battery, Doze, hemat daya, jaringan putus-sambung.

---

## 8. Uji Baterai & Durasi 24 Jam

- Target: **< 5% per 24 jam** idle + penggunaan wajar.
- Alat: Battery Historian, catat wake locks & alarm.
- Bandingkan foreground service vs WorkManager.

---

## 9. Otomasi di CI

| Tahap | Perintah | Wajib? |
|---|---|---|
| Lint | `./gradlew lint ktlintCheck` | Ya |
| Unit | `./gradlew testDebugUnitTest` | Ya |
| Integrasi | `./gradlew connectedDebugAndroidTest` (emulator) | Malam / PR berlabel |
| Cakupan | Jacoco, ambang modul `core-policy` ≥ 90% | Ya |
| Build | `./gradlew assembleDebug` | Ya |

### Alat verifikasi visual (bukan test)

Beberapa keadaan layar sulit dipicu manual (waktu bermain habis, profil terisi).
Kelas `*ForVisualCheck` di `app-child/src/androidTest` dan `app-parent/src/androidTest`
mengisi **data nyata** ke penyimpanan aplikasi lewat API yang sama dengan aplikasi,
lalu layar diperiksa dengan tangkapan gambar:

```bash
adb install -r app-child/build/outputs/apk/debug/app-child-debug.apk
./gradlew :app-child:connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=id.penjagaanak.child.SeedLauncherDataForVisualCheck \
  -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true
adb shell am start -n id.penjagaanak.child/.MainActivity
```

Aturan untuk kelas ini:

- **Tidak berisi asersi** — tidak pernah menjadi bukti "lulus"; buktinya adalah
  tangkapan layar yang diperiksa manusia.
- **Tidak dijalankan di CI** (dipilih lewat `-Pandroid.testInstrumentationRunnerArguments.class`).
- Angka yang ditulis berasal dari perhitungan aplikasi sendiri, bukan angka yang
  disuntikkan langsung — supaya yang diperiksa adalah jalur nyata (Larangan L8).

> Saat memakai dua test dalam satu kelas yang berbagi satu database, **bersihkan tabel
> lebih dulu**. Pernah terjadi angka tampil 150 menit padahal seed menulis 70 menit;
> penyebabnya sisa data test sebelumnya, bukan bug aplikasi.

---

## 10. Definisi "Lulus Rilis"
Lihat Lampiran C `RANCANGAN.md` (Checklist Rilis APK). Semua kotak tercentang + tidak ada bug level tinggi terbuka.
