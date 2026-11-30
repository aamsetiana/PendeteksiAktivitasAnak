# WORKFLOW.md — Alur Kerja Pengembangan & Rilis

> Rujukan: `AGENTS.md` §6–7, `RANCANGAN.md` §8. Dokumen ini menjabarkan alur harian dari ide → kode → rilis.

---

## 1. Alur Fitur (dari ide ke main)

```
Ide / Issue
   │
   ▼
[1] Tulis issue berisi: tujuan, rujukan dokumen, acceptance criteria
   │
   ▼
[2] Buat branch: feat/<slug>  (dari main terbaru)
   │
   ▼
[3] Implementasi minimal + test
   │
   ▼
[4] Perbarui dokumen bila kontrak berubah (API/DATABASE/PRD)
   │
   ▼
[5] Buka PR: tujuan, ruang lingkup, cara uji, rujukan
   │
   ▼
[6] Review (≥1; Tech Lead untuk arsitektur) + CI hijau
   │
   ▼
[7] Squash merge ke main (pesan Conventional Commits)
   │
   ▼
[8] Hapus branch
```

---

## 2. Template Issue

```
## Tujuan
<apa yang ingin dicapai>

## Rujukan
RANCANGAN §x / PRD FR-y

## Acceptance Criteria
- [ ] ...
- [ ] ...

## Ruang lingkup (file/modul)
- ...

## Di luar ruang lingkup
- ...
```

---

## 3. Template Pull Request

```
## Ringkasan
<1–3 baris>

## Rujukan
RANCANGAN §x / PRD FR-y

## Perubahan
- path — alasan

## Cara uji
1. ...
2. ...

## Dampak kontrak
<API/skema/PRD berubah? update dokumen mana>

## Checklist
- [ ] Sesuai dokumen rujukan
- [ ] Test ditambah
- [ ] Lint & build hijau
- [ ] Tidak ada kredensial
```

---

## 4. Alur Rilis APK (GitHub Releases)

```
main (hijau)
   │
   ▼
Tag: vX.Y.Z  (SemVer)
   │
   ▼
GitHub Actions "release" workflow:
   - lint + unit test + build release (signed)
   - upload APK ke GitHub Release (child + parent)
   - generate catatan rilis dari commit
   │
   ▼
Sebar APK ke keluarga pilot (link rilis)
```

**Versi SemVer:** `MAJOR.MINOR.PATCH`
- MAJOR: perubahan breaking (jarang; mis. kontrak API tak kompatibel).
- MINOR: fitur baru.
- PATCH: perbaikan bug.

**Contoh workflow (`.github/workflows/release.yml`):**
```yaml
name: release
on:
  push:
    tags: ['v*']
jobs:
  build:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with: { distribution: temurin, java-version: '17' }
      - run: ./gradlew lint testDebugUnitTest assembleRelease
      - uses: softprops/action-gh-release@v2
        with:
          files: |
            app-child/build/outputs/apk/release/*.apk
            app-parent/build/outputs/apk/release/*.apk
```
> Secret signing (`*_KEYSTORE_BASE64`, `*_KEY_ALIAS`, `*_KEY_PASSWORD`) disimpan di GitHub Secrets.

---

## 5. Job Terjadwal di CI

| Workflow | Jadwal | Tugas |
|---|---|---|
| `ci.yml` | Setiap PR/push | lint, test, build |
| `backup.yml` | Mingguan | `pg_dump` subset → artefak privat |
| `keepalive.yml` | Harian | ping Supabase agar tidak di-pause |

---

## 6. Manajemen Dokumen

- `RANCANGAN.md` — sumber kebenaran desain.
- `PRD.md` — kebutuhan produk.
- `API.md`, `DATABASE.md` — kontrak teknis.
- `TESTING.md`, `WORKFLOW.md`, `SECURITY-PRIVACY.md` — bagaimana kita bekerja & jaminan.
- `ROADMAP.md` — rencana bertahap.
- `ADR/` — keputusan arsitektur (satu file per keputusan).
- `CHANGELOG.md` — riwayat perubahan yang tampak ke pengguna/klien.

**Aturan:** perubahan perilaku/kontrak → PR wajib menyentuh dokumen terkait. Tanpa itu, PR ditahan.

---

## 7. Branch Protection (`main`)
- Wajib PR + ≥1 approval.
- CI wajib hijau.
- Tidak boleh force-push.
- Tidak boleh merge sendiri tanpa review (kecuali dokumen/perbaikan typo kecil, kebijakan tim).

---

## 8. Eskalasi
- Blokir > 30 menit → issue, tandai Tech Lead.
- Perlu perubahan Non-Goals/keputusan final → hentikan, ajukan ke PO/Tech Lead.
