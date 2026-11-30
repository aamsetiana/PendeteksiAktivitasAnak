# CHANGELOG

Format mengikuti [Keep a Changelog](https://keepachangelog.com/id/1.1.0/) dan [SemVer](https://semver.org/lang/id/).

## [Unreleased]

### Added
- Dokumen perencanaan lengkap:
  - `RANCANGAN.md` (v2.0, sumber kebenaran desain)
  - `PRD.md`, `AGENTS.md`, `API.md`, `DATABASE.md`
  - `SECURITY-PRIVACY.md`, `TESTING.md`, `WORKFLOW.md`, `ROADMAP.md`
  - `ADR/` (catatan keputusan arsitektur)
- Struktur repo multi-modul (rencana).

### Notes
- Belum ada kode implementasi. Proyek pada Fase 0 (perencanaan).

### Tooling
- Memasang 5 agent skill (lihat `TOOLING.md`), dengan commit dipin di `skills-lock.json`:
  - `security-audit` (cloudflare/security-audit-skill) — `.agents/skills/security-audit/`
  - `hallmark` (Nutlope/hallmark) — `.agents/skills/hallmark/`
  - `graphify` (Graphify-Labs/graphify) — `.agents/skills/graphify/`
  - `impeccable` (pbakaus/impeccable) — `.claude/skills/`, `.opencode/skills/`
  - `ECC` (affaan-m/ECC, profil minimal) — `~/.config/opencode/`
- Menambahkan `.gitignore` (secret, build, output skill) dan `TOOLING.md`.
- `PRODUCT.md` dibuat via `/impeccable init` (Platform: android; pengguna pilot = keluarga sendiri; merek prioritas Xiaomi/Oppo/Vivo/Samsung; batasan: gratis, bahasa Indonesia, tanpa pelacak).
- `uv` + `graphify` CLI terpasang; `.graphifyignore` disiapkan (graf kode dibangun setelah modul Kotlin ada).
