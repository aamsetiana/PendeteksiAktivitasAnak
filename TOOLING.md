# TOOLING.md — Agent Skills Terpasang di Proyek Ini

Dokumen ini mencatat **lima agent skill** yang sudah dipasang di repo, di mana ia berada, cara memakainya untuk proyek "Penjaga Anak", dan batasan keamanannya.

> Semua skill hanya **alat bantu**. Sumber kebenaran tetap `RANCANGAN.md` / `PRD.md`. Aturan kerja tetap `AGENTS.md` (terutama Larangan Keras §5).

---

## 1. Ringkasan Instalasi

| # | Skill | Sumber | Lisensi | Lokasi di repo | Dipasang via |
|---|---|---|---|---|---|
| 1 | **security-audit** | cloudflare/security-audit-skill | MIT | `.agents/skills/security-audit/` | `npx skills add` |
| 2 | **hallmark** | Nutlope/hallmark | MIT | `.agents/skills/hallmark/` | `npx skills add` |
| 3 | **graphify** | Graphify-Labs/graphify | Apache-2.0 + MIT | `.agents/skills/graphify/` | `npx skills add` |
| 4 | **impeccable** | pbakaus/impeccable | Apache-2.0 | `.claude/skills/impeccable/`, `.opencode/skills/impeccable/` | `npx impeccable install` |
| 5 | **ECC** | affaan-m/ECC | MIT | `~/.config/opencode/skills/` (+ `opencode.json`) | `npx ecc-universal install` |

Versi dikunci di **`skills-lock.json`** (commit hash tiap skill) — jangan diedit manual; untuk update, jalankan ulang perintah di §6.

---

## 2. security-audit (Cloudflare)

**Apa:** Skill audit keamanan multi-fase (recon → hunting → validasi adversarial → findings.json tervalidasi) yang menghasilkan `REPORT.md` / `FINDINGS-DETAIL.md`.

**Kapan dipakai di proyek ini:**
- Sebelum rilis besar (Fase 5 & 7), audit menyeluruh.
- Fokus area berisiko: **RLS Supabase**, **token perangkat anak**, **VpnService/DNS parsing**, **deep-link & exported component**, **Accessibility handler**, **Edge Functions**.

**Cara pakai (dalam agent):**
```
security audit this codebase
do a security review of the supabase/ RLS policies and Edge Functions
```

**Catatan:** gunakan output ke folder yang di-`.gitignore` (`security-audit-out/`). Fase pengujian dinamis butuh sandbox; tanpa itu skill menandai temuan sebagai `needs_validation`.

**Hubungan dokumen:** hasil audit masuk ke `SECURITY-PRIVACY.md` (model ancaman T1–T10) sebagai tindak lanjut.

---

## 3. impeccable (Paul Bakaus)

**Apa:** Kosakata desain untuk agent — `critique`, `audit`, `polish`, `harden`, `distill`, dll. Punya **mode native** (Material 3) untuk Android/Compose.

**Kapan dipakai:**
- Review UX layar **Parent App** & **Child Agent** (Compose).
- Audit aksesibilitas, kontras, hierarki tipografi, edge case (overflow, i18n).
- Menghasilkan `PRODUCT.md` dan `DESIGN.md` (simpan di repo).

**Setup (sekali per proyek):**
- Set `## Platform` di `PRODUCT.md` ke `android` agar audit memakai HIG/Material 3 dan membaca sumber Compose.
- ✅ **Sudah dilakukan:** `PRODUCT.md` ada dengan `Platform: android`. `impeccable context` kini me-resolve `platform: android`.

**Cara pakai:**
```
/impeccable init
/impeccable critique the child block screen
/impeccable audit the parent onboarding flow
/impeccable harden the access-request screen
```

**Batasan:** detektor `detect` & live-mode berbasis HTML/CSS → **web-only**, tidak dipakai untuk Compose. Untuk Compose gunakan command native (`audit`, `adapt`, `critique`).

---

## 4. hallmark (Together AI)

**Apa:** Skill desain untuk **halaman/situs baru** yang menolak tampilan "AI slop" (65+ tema material, lint di browser, reviewer fresh-context).

**Kapan dipakai:**
- Membuat **landing page** proyek, halaman **kebijakan privasi** (publik via GitHub Pages), atau halaman "unduh APK".
- **Bukan** untuk layar aplikasi Android (itu domain impeccable).

**Cara pakai:**
```
/hallmark build a landing page for Penjaga Anak with a privacy-first tone
/hallmark audit ./site/index.html
```

**Catatan:** jangan pakai pada desain yang sudah ada kecuali eksplisit (`redesign`/`audit`).

---

## 5. graphify (Graphify Labs)

**Apa:** Mengubah codebase + dokumen + skema SQL menjadi **knowledge graph** (AST tree-sitter, lokal), lalu bisa `query`/`path`/`explain`.

**Kapan dipakai:**
- Onboarding modul baru; sebelum perubahan besar lintas modul (`core-policy` ↔ `core-data` ↔ `supabase`).
- Menelusuri keterkaitan kontrak: `ReasonCode` → API → tabel.
- Menemukan "god nodes" (komponen pusat) agar refactor aman.

**Install & build:**
```
uv tool install graphifyy      # CLI (atau pipx install graphifyy)
graphify install --project     # pasang skill project-scoped
/graphify .                    # bangun graf
```

**Status di repo ini:** CLI sudah terpasang (`uv tool install graphifyy` → `graphify 0.9.123`). `.graphifyignore` sudah dibuat agar skill pihak ketiga (`.agents/`, `.claude/`, `.opencode/`) tidak ikut dipindai.

> **Catatan:** saat ini repo masih **docs-only** (belum ada kode Kotlin/SQL), sehingga graf kode masih kosong. Jalankan build setelah modul Kotlin pertama ada:
> ```
> graphify extract . --code-only          # fokus kode, tanpa LLM (gratis & privat)
> graphify cluster-only .                 # hasilkan GRAPH_REPORT.md + beri nama komunitas
> ```
> Untuk memetakan **dokumen** (RANCANGAN/PRD/API) ke graf, butuh backend semantik (API key Gemini/Claude/OpenAI, atau `--backend ollama` untuk lokal): `graphify extract . --backend ollama`.

**Query:**
```
/graphify query "how does a policy change reach the child device?"
/graphify path "PolicyEngine" "policy_meta"
/graphify explain "EventQueue"
```

**Output:** `graphify-out/` (gitignored) berisi `graph.html`, `GRAPH_REPORT.md`, `graph.json`. Commit `GRAPH_REPORT.md` bila ingin dijadikan konteks bersama.

**Privasi:** kode diparsing lokal (tanpa LLM); dokumen/PDF butuh backend semantik. Untuk repo dengan batasan data, gunakan `graphify extract . --code-only` atau `--backend ollama`.

---

## 6. ECC (affaan-m)

**Apa:** "Agent harness OS" — alur `plan → test → implement → review → verify → remember`. Menyediakan skill seperti `tdd-workflow`, `verification-loop`, `architecture-decision-records`, `codebase-onboarding`, `git-workflow`, dan `AgentShield` (scan konfigurasi agent).

**Instalasi yang dipakai:** profil **minimal** untuk **opencode** (di `~/.config/opencode/`), bukan ke repo agar tidak menumpuk artefak.

**Kapan dipakai:**
- `tdd-workflow` untuk `core-policy` (test dulu, lalu implementasi) — selaras `TESTING.md`.
- `verification-loop` sebelum PR: build → type check → lint → test → security grep → diff review.
- `architecture-decision-records` untuk membuat ADR baru (format kita di `ADR/`).
- `/ecc:plan "<fitur>"` untuk memecah tugas sebelum koding.

**Cara pakai di opencode:** panggil skill lewat nama (mis. minta "use tdd-workflow for PolicyEngine"). Untuk update:
```
npx ecc-universal@2.2.3 install --profile minimal --target opencode
```

---

## 7. Matriks "Tugas → Skill"

| Tugas | Skill utama | Pendukung |
|---|---|---|
| Audit keamanan RLS/token/VPN | security-audit | ECC security grep |
| Implementasi `core-policy` | ECC `tdd-workflow` | — |
| Review UX layar Compose | impeccable | — |
| Landing page / halaman privasi | hallmark | impeccable `audit` |
| Pahami keterkaitan modul | graphify | ECC `codebase-onboarding` |
| Verifikasi sebelum PR | ECC `verification-loop` | TESTING.md |
| Catat keputusan | ECC `architecture-decision-records` | `ADR/` |

---

## 8. Batasan & Keamanan (WAJIB)

Skill berjalan dengan **hak penuh agent** (baca/tulis file, jalankan perintah). Karena itu:

1. **Review skill sebelum dipakai** — semua sudah dari sumber resmi dan dipin di `skills-lock.json`.
2. **Jangan tambah skill dari mirror/tak resmi** (ECC & Graphify eksplisit memperingatkan soal re-upload pihak ketiga).
3. **Skill tidak boleh melanggar Larangan Keras `AGENTS.md` §5** (mis. menyadap isi pesan, menyembunyikan app, SDK pelacak).
4. **Jangan** menjalankan skill yang meng-upload kode/dokumen ke layanan luar tanpa persetujuan (cek: graphify `--code-only`/`ollama`; impeccable telemetry bisa dimatikan dengan `DO_NOT_TRACK=1`).
5. **Jangan commit** output audit/laporan berisi detail kerentanan mentah ke repo publik.

---

## 9. Update & Pemeliharaan

```bash
# 1. Memperbarui 3 skill dari Skills CLI (graphify, hallmark, security-audit)
npx -y skills add cloudflare/security-audit-skill
npx -y skills add nutlope/hallmark
npx -y skills add Graphify-Labs/graphify
# lalu commit perubahan skills-lock.json

# 2. Memperbarui impeccable
npx -y impeccable update

# 3. Memperbarui ECC (profil minimal, opencode)
npx -y ecc-universal@2.2.3 install --profile minimal --target opencode
```

Setelah update, **beda versi dicatat** di `CHANGELOG.md` (baris singkat cukup).

---

## 10. Struktur File yang Ditambahkan

```
.agents/skills/{security-audit,hallmark,graphify}/   # skill project-scoped
.claude/skills/impeccable/ , .claude/agents/...        # impeccable (Claude)
.opencode/skills/impeccable/, .opencode/commands/...   # impeccable (OpenCode)
skills-lock.json                                       # pin commit skill
.gitignore                                             # abaikan state/cache/output
PRODUCT.md, DESIGN.md                                  # dibuat oleh /impeccable init (nanti)
graphify-out/                                          # output graf (gitignored)
```
