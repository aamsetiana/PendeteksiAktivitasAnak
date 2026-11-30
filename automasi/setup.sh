#!/usr/bin/env bash
# =============================================================================
#  automasi/setup.sh — Pasang & siapkan semua automasi untuk proyek Penjaga Anak
#  Idempoten: aman dijalankan ulang kapan saja.
#
#  Yang dilakukan:
#   1. Cek prasyarat (node, git, java, uv) & pasang bila perlu
#   2. Pasang git hooks (pre-commit: format+lint cepat; pre-push: verifikasi)
#   3. Siapkan .impeccable/config.json (buildPath code-first untuk app Android)
#   4. Cek/Install CLI graphify & bangun graf bila ada kode
#   5. Verifikasi skill terpasang (skills-lock.json)
# =============================================================================
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

# Siapkan JAVA_HOME/Android SDK otomatis.
if [ -f "$ROOT/automasi/env.sh" ]; then . "$ROOT/automasi/env.sh"; fi

GREEN="\033[0;32m"; YELLOW="\033[1;33m"; RED="\033[0;31m"; BLUE="\033[0;34m"; NC="\033[0m"
say()  { echo -e "${BLUE}▸${NC} $*"; }
ok()   { echo -e "${GREEN}✓${NC} $*"; }
warn() { echo -e "${YELLOW}!${NC} $*"; }
fail() { echo -e "${RED}✗${NC} $*"; }

export PATH="$HOME/.local/bin:$PATH"

echo -e "${BLUE}══════════════════════════════════════════════════════════${NC}"
echo -e "${BLUE}  Penjaga Anak — Setup Automasi Agent Skills${NC}"
echo -e "${BLUE}══════════════════════════════════════════════════════════${NC}"

# ---------------------------------------------------------------------------
# 1. Prasyarat
# ---------------------------------------------------------------------------
say "Memeriksa prasyarat…"

if ! command -v git >/dev/null 2>&1; then fail "git tidak ditemukan"; exit 1; fi
ok "git $(git --version | awk '{print $3}')"

if [ ! -d .git ]; then
  say "Inisialisasi repo git…"
  git init -q
fi
ok "repo git aktif"

if ! command -v node >/dev/null 2>&1; then
  warn "node tidak ditemukan — skill CLI & detector butuh Node 18+"
else
  ok "node $(node --version)"
fi

if ! command -v uv >/dev/null 2>&1; then
  say "Memasang uv (untuk graphify)…"
  curl -LsSf https://astral.sh/uv/install.sh | sh >/dev/null 2>&1 || warn "gagal memasang uv (lewati graphify)"
  export PATH="$HOME/.local/bin:$PATH"
fi
command -v uv >/dev/null 2>&1 && ok "uv $(uv --version 2>/dev/null | awk '{print $2}')" || warn "uv tidak tersedia"

if command -v java >/dev/null 2>&1; then
  ok "java tersedia"
else
  warn "java tidak ditemukan (dibutuhkan saat build Android; Android Studio membawa JDK)"
fi

# ---------------------------------------------------------------------------
# 2. Git hooks
# ---------------------------------------------------------------------------
say "Memasang git hooks…"
HOOKS_SRC="$ROOT/automasi/hooks"
HOOKS_DST="$ROOT/.git/hooks"
if [ -d "$HOOKS_SRC" ]; then
  for h in pre-commit pre-push; do
    if [ -f "$HOOKS_SRC/$h" ]; then
      cp "$HOOKS_SRC/$h" "$HOOKS_DST/$h"
      chmod +x "$HOOKS_DST/$h"
      ok "hook terpasang: $h"
    fi
  done
  # pakai folder hooks custom agar tidak tertimpa `git init`/clone lain
  git config core.hooksPath .githooks
  mkdir -p "$ROOT/.githooks"
  cp "$HOOKS_SRC/pre-commit" "$HOOKS_SRC/pre-push" "$ROOT/.githooks/" 2>/dev/null || true
  chmod +x "$ROOT/.githooks/"* 2>/dev/null || true
  ok "core.hooksPath → .githooks"
else
  warn "folder automasi/hooks tidak ditemukan (lewati)"
fi

# ---------------------------------------------------------------------------
# 3. Konfigurasi Impeccable
# ---------------------------------------------------------------------------
say "Menyiapkan konfigurasi Impeccable…"
mkdir -p .impeccable
if [ ! -f .impeccable/config.json ]; then
  cat > .impeccable/config.json <<'JSON'
{
  "buildPath": "code",
  "telemetry": false
}
JSON
  ok "dibuat .impeccable/config.json (code-first, telemetry off)"
else
  ok ".impeccable/config.json sudah ada (dibiarkan)"
fi
# Pastikan telemetry mati (privasi)
if command -v grep >/dev/null 2>&1 && ! grep -q '"telemetry"' .impeccable/config.json 2>/dev/null; then
  warn "tambahkan \"telemetry\": false ke .impeccable/config.json secara manual"
fi

# ---------------------------------------------------------------------------
# 4. Graphify: pasang CLI + build graf bila ada kode
# ---------------------------------------------------------------------------
say "Menyiapkan Graphify…"
if ! command -v graphify >/dev/null 2>&1; then
  if command -v uv >/dev/null 2>&1; then
    uv tool install graphifyy >/dev/null 2>&1 && ok "graphify terpasang" || warn "gagal memasang graphify"
  fi
else
  ok "graphify $(graphify --version 2>/dev/null | awk '{print $2}')"
fi

CODE_COUNT=$(find . -type f \( -name '*.kt' -o -name '*.kts' -o -name '*.java' -o -name '*.sql' -o -name '*.ts' \) \
  -not -path './.git/*' -not -path './.agents/*' -not -path './.claude/*' -not -path './.opencode/*' \
  -not -path '*/build/*' | wc -l | tr -d ' ')
if command -v graphify >/dev/null 2>&1; then
  if [ "$CODE_COUNT" -gt 0 ]; then
    say "Menemukan $CODE_COUNT file kode — membangun graf…"
    graphify extract . --code-only >/dev/null 2>&1 && graphify cluster-only . >/dev/null 2>&1 \
      && ok "graf dibangun: graphify-out/" || warn "build graf gagal (lanjut)"
  else
    warn "belum ada kode — graf dibangun otomatis saat pre-push/CI setelah modul pertama ada"
  fi
fi

# ---------------------------------------------------------------------------
# 5. Verifikasi skill
# ---------------------------------------------------------------------------
say "Memverifikasi skill terpasang…"
if [ -f skills-lock.json ] && command -v node >/dev/null 2>&1; then
  node -e '
    const l = require("./skills-lock.json");
    const fs = require("fs");
    const dirs = [".agents/skills", ".claude/skills", ".opencode/skills"];
    let missing = [];
    for (const name of Object.keys(l.skills)) {
      const found = dirs.some(d => fs.existsSync(`${d}/${name}`));
      if (!found) missing.push(name);
      console.log((found ? "  ✓ " : "  ✗ ") + name);
    }
    if (missing.length) { console.log("  ! hilang: " + missing.join(", ") + " — jalankan: npx -y skills add <repo>"); }
  '
  ok "skill-lock: $(node -e 'console.log(Object.keys(require("./skills-lock.json").skills).length)') skill tercatat"
else
  warn "skills-lock.json tidak ditemukan"
fi

# ---------------------------------------------------------------------------
# Selesai
# ---------------------------------------------------------------------------
echo
echo -e "${GREEN}══════════════════════════════════════════════════════════${NC}"
ok "Setup automasi selesai."
echo
echo "Perintah harian yang tersedia:"
echo "  automasi/check.sh          → verifikasi cepat (lint+test+audit) sebelum commit"
echo "  automasi/check.sh --full   → verifikasi penuh + security-audit + design audit + graf"
echo "  git commit / git push      → hook pre-commit & pre-push berjalan otomatis"
echo
echo "Selanjutnya: lihat ROADMAP.md — Fase 1 (pencatatan aktivitas & aturan aplikasi)."
echo -e "${GREEN}══════════════════════════════════════════════════════════${NC}"
