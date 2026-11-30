#!/usr/bin/env bash
# =============================================================================
#  automasi/check.sh — Satu perintah untuk semua verifikasi otomatis
#
#  Pemakaian:
#    automasi/check.sh            # cepat: format, lint, unit test (bila ada)
#    automasi/check.sh --full     # + security-audit prompt, design audit, build graf
#
#  Exit code != 0 bila ada kegagalan → bisa dipakai di hook & CI.
#  Semua langkah "lewati dengan aman" bila modul/kode belum ada (docs-only).
# =============================================================================
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
export PATH="$HOME/.local/bin:$PATH"

FULL=0; [ "${1:-}" = "--full" ] && FULL=1

GREEN="\033[0;32m"; YELLOW="\033[1;33m"; RED="\033[0;31m"; BLUE="\033[0;34m"; NC="\033[0m"
step() { echo -e "\n${BLUE}▶ $*${NC}"; }
ok()   { echo -e "${GREEN}  ✓ $*${NC}"; }
warn() { echo -e "${YELLOW}  ! $*${NC}"; }
bad()  { echo -e "${RED}  ✗ $*${NC}"; }

FAILED=0
run() { # run "nama" "perintah"
  local name="$1"; shift
  step "$name"
  if "$@" ; then ok "$name lulus"; else bad "$name GAGAL"; FAILED=1; fi
}

has_gradle() { [ -x "./gradlew" ] || [ -f "./settings.gradle" ] || [ -f "./settings.gradle.kts" ]; }
has_kt() { find . -type f -name '*.kt' -not -path './.git/*' -not -path './.agents/*' -not -path './.claude/*' -not -path './.opencode/*' -not -path '*/build/*' | grep -q .; }
has_sql() { find . -type f -name '*.sql' -path '*/supabase/*' -not -path '*/build/*' | grep -q .; }

echo -e "${BLUE}══════════════════════════════════════════════════════════${NC}"
echo -e "${BLUE}  Penjaga Anak — Pemeriksaan Otomatis $([ $FULL -eq 1 ] && echo '(FULL)' || echo '(cepat)')${NC}"
echo -e "${BLUE}══════════════════════════════════════════════════════════${NC}"

# ---------------------------------------------------------------------------
# 1. Dokumen wajib tetap ada (tidak boleh hilang)
# ---------------------------------------------------------------------------
step "Dokumen inti"
REQ_DOCS="RANCANGAN.md PRD.md AGENTS.md API.md DATABASE.md TESTING.md SECURITY-PRIVACY.md PRODUCT.md TOOLING.md"
MISSING=""
for d in $REQ_DOCS; do [ -f "$d" ] || MISSING="$MISSING $d"; done
if [ -z "$MISSING" ]; then ok "semua dokumen inti ada"; else bad "dokumen hilang:$MISSING"; FAILED=1; fi

# ---------------------------------------------------------------------------
# 2. Android: format + lint + unit test
# ---------------------------------------------------------------------------
if has_gradle && has_kt; then
  run "ktlint / format" ./gradlew --quiet ktlintCheck 2>/dev/null || warn "task ktlintCheck tidak ada (lewati)"
  run "lint"          ./gradlew --quiet lint
  run "unit test"     ./gradlew --quiet testDebugUnitTest
  # Cakupan core-policy (bila ada task-nya)
  if [ -d core-policy ]; then
    step "Cakupan core-policy"
    if ./gradlew :core-policy:tasks --all 2>/dev/null | grep -qi jacocoTestReport; then
      ./gradlew --quiet :core-policy:jacocoTestReport >/dev/null 2>&1 && ok "laporan cakupan dibuat" || warn "jacoco gagal"
    else
      warn "jacoco belum dikonfigurasi untuk core-policy"
    fi
  fi
else
  warn "belum ada Gradle/Kotlin — lewati build & test Android (status: docs-only)"
fi

# ---------------------------------------------------------------------------
# 3. Backend: uji RLS (bila ada supabase lokal)
# ---------------------------------------------------------------------------
if has_sql; then
  if command -v supabase >/dev/null 2>&1; then
    run "supabase db lint" supabase db lint
  else
    warn "supabase CLI tidak ada — lewati lint SQL"
  fi
else
  warn "belum ada migrasi SQL di supabase/ — lewati"
fi

# ---------------------------------------------------------------------------
# 4. Design detector (impeccable) — hanya bila ada UI web/HTML; Compose = manual
# ---------------------------------------------------------------------------
if command -v node >/dev/null 2>&1 && ls .opencode/skills/impeccable/scripts/impeccable >/dev/null 2>&1; then
  if find . -type f \( -name '*.html' -o -name '*.tsx' -o -name '*.jsx' \) -not -path './.git/*' -not -path './.agents/*' -not -path './.claude/*' -not -path './.opencode/*' | grep -q .; then
    step "Design detector (impeccable)"
    .opencode/skills/impeccable/scripts/impeccable detect --json . >/tmp/impeccable-detect.json 2>/dev/null \
      && ok "detector bersih" || { warn "detector menemukan isu (lihat /tmp/impeccable-detect.json)"; }
  else
    echo; warn "detector impeccable = web-only; UI Compose diverifikasi manual (Material 3)"
  fi
fi

# ---------------------------------------------------------------------------
# 5. FULL saja: security-audit + graf + telemetry
# ---------------------------------------------------------------------------
if [ $FULL -eq 1 ]; then
  step "Security audit (Cloudflare)"
  echo "  → Jalankan di agent: \"security audit this codebase\" (fokus: supabase RLS, token perangkat, VPN, deep-link)."
  echo "  → Output ke security-audit-out/ (gitignored). Ini prompt, bukan otomatis penuh."

  if command -v graphify >/dev/null 2>&1; then
    if has_kt || has_sql; then
      run "graphify build" graphify extract . --code-only
      graphify cluster-only . >/dev/null 2>&1 || warn "cluster-only gagal"
      ok "graf diperbarui: graphify-out/"
    else
      warn "belum ada kode untuk graf"
    fi
  else
    warn "graphify tidak terpasang (automasi/setup.sh)"
  fi
fi

# ---------------------------------------------------------------------------
# Ringkasan
# ---------------------------------------------------------------------------
echo
if [ $FAILED -eq 0 ]; then
  echo -e "${GREEN}════════ LULUS ════════${NC}"
else
  echo -e "${RED}════════ GAGAL — perbaiki di atas ════════${NC}"
fi
exit $FAILED
