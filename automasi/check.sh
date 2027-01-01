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

# Node/npx sering hanya ada di lokasi paket manager (Homebrew, dsb.) yang tidak
# masuk PATH saat skrip dijalankan dengan lingkungan minimal (mis. `env -i`, hook
# git, atau CI). Tanpa ini pemeriksaan Edge Function diam-diam dilewati padahal
# `npx` tersedia di mesin — dan function yang rusak bisa lolos ke produksi.
for dir in /opt/homebrew/bin /usr/local/bin "$HOME/.nvm/versions/node"/*/bin; do
  if [ -d "$dir" ] && [ -x "$dir/npx" ]; then
    case ":$PATH:" in *":$dir:"*) ;; *) PATH="$dir:$PATH" ;; esac
  fi
done
export PATH

# Siapkan JAVA_HOME/Android SDK (JDK 17, dll). No-op bila tidak ada.
if [ -f "$ROOT/automasi/env.sh" ]; then . "$ROOT/automasi/env.sh"; fi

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
# `grep -q` keluar begitu menemukan baris pertama, sehingga `find` di sisi kiri
# pipa menerima SIGPIPE (exit 141). Dengan `set -o pipefail` seluruh pipa
# dianggap gagal — padahal file-nya ada. Akibatnya blok pemeriksaan Android
# dilewati diam-diam sementara skrip tetap melaporkan LULUS. Pakai `grep -m1`
# yang membaca sampai habis, atau `head -1` lewat variabel, agar tidak SIGPIPE.
has_kt() { [ -n "$(find . -type f -name '*.kt' -not -path './.git/*' -not -path './.agents/*' -not -path './.claude/*' -not -path './.opencode/*' -not -path '*/build/*' -print -quit)" ]; }
has_sql() { [ -n "$(find . -type f -name '*.sql' -path '*/supabase/*' -not -path '*/build/*' -print -quit)" ]; }
has_web() { [ -n "$(find . -type f \( -name '*.html' -o -name '*.tsx' -o -name '*.jsx' \) -not -path './.git/*' -not -path './.agents/*' -not -path './.claude/*' -not -path './.opencode/*' -not -path './graphify-out/*' -not -path '*/build/*' -not -path '*/node_modules/*' -print -quit)" ]; }

echo -e "${BLUE}══════════════════════════════════════════════════════════${NC}"
echo -e "${BLUE}  Penjaga Anak — Pemeriksaan Otomatis $([ $FULL -eq 1 ] && echo '(FULL)' || echo '(cepat)')${NC}"
echo -e "${BLUE}══════════════════════════════════════════════════════════${NC}"

# ---------------------------------------------------------------------------
# 1. Dokumen wajib tetap ada (tidak boleh hilang)
# ---------------------------------------------------------------------------
step "Dokumen inti"
REQ_DOCS="RANCANGAN.md PRD.md AGENTS.md API.md DATABASE.md TESTING.md SECURITY-PRIVACY.md PRODUCT.md TOOLING.md DESIGN.md KOLABORASI.md desain/README.md"
MISSING=""
for d in $REQ_DOCS; do [ -f "$d" ] || MISSING="$MISSING $d"; done
if [ -z "$MISSING" ]; then ok "semua dokumen inti ada"; else bad "dokumen hilang:$MISSING"; FAILED=1; fi

# ---------------------------------------------------------------------------
# 2. Android: format + lint + unit test
# ---------------------------------------------------------------------------
if has_gradle && has_kt; then
  # Keluaran `gradlew :tasks --all` ditampung dulu, bukan dialirkan ke `grep -qi`:
  # `grep -q` keluar pada kecocokan pertama sehingga Gradle kena SIGPIPE, dan
  # dengan `set -o pipefail` hasilnya dianggap gagal — gerbang ktlint/cakupan
  # terlewati diam-diam. Variabel menghilangkan pipa sepenuhnya.
  GRADLE_TASKS="$(./gradlew :tasks --all 2>/dev/null || true)"
  # ktlint opsional (tidak dikonfigurasi di scaffold awal).
  if grep -qi ktlintCheck <<<"$GRADLE_TASKS"; then
    run "ktlint" ./gradlew --quiet ktlintCheck
  else
    warn "ktlint belum dikonfigurasi (lewati)"
  fi
  run "lint"       ./gradlew --quiet lint
  run "unit test"  ./gradlew --quiet testDebugUnitTest
  # Cakupan core-policy (bila ada task-nya)
  if [ -d core-policy ]; then
    step "Cakupan core-policy"
    CORE_TASKS="$(./gradlew :core-policy:tasks --all 2>/dev/null || true)"
    if grep -qi jacocoTestReport <<<"$CORE_TASKS"; then
      ./gradlew --quiet :core-policy:jacocoTestReport >/dev/null 2>&1 && ok "laporan cakupan dibuat" || warn "jacoco gagal"
      # Gerbang cakupan ≥ 90% (INSTRUCTION).
      if command -v python3 >/dev/null 2>&1 && [ -f core-policy/build/reports/jacoco/test/jacocoTestReport.xml ]; then
        PCT=$(python3 - <<'PY'
import xml.etree.ElementTree as ET
r = ET.parse('core-policy/build/reports/jacoco/test/jacocoTestReport.xml').getroot()
c = next(x for x in r.findall('counter') if x.get('type') == 'INSTRUCTION')
cov, miss = int(c.get('covered')), int(c.get('missed'))
print(f"{100*cov/(cov+miss):.1f}")
PY
)
        awk "BEGIN{exit !($PCT>=90)}" && ok "cakupan core-policy ${PCT}% (≥ 90%)" || { bad "cakupan core-policy ${PCT}% < 90%"; FAILED=1; }
      fi
    else
      warn "jacoco belum dikonfigurasi untuk core-policy"
    fi
  fi
else
  warn "belum ada Gradle/Kotlin — lewati build & test Android (status: docs-only)"
fi

# ---------------------------------------------------------------------------
# 3. Backend: uji RLS (bila ada supabase lokal)
#    `supabase db lint` butuh tambang lokal berjalan (Docker). Bila tidak ada,
#    hanya peringatan — bukan kegagalan — agar CI lokal tanpa Docker tetap hijau.
# ---------------------------------------------------------------------------
if has_sql; then
  if command -v supabase >/dev/null 2>&1 || command -v npx >/dev/null 2>&1; then
    SB=(supabase); command -v supabase >/dev/null 2>&1 || SB=(npx -y supabase)
    if "${SB[@]}" db lint >/tmp/supabase-lint.log 2>&1; then
      step "supabase db lint"; ok "lint SQL lulus"
    elif grep -qiE "ECONNREFUSED|DbConnectError|Docker|supabase start" /tmp/supabase-lint.log; then
      warn "supabase lokal tidak berjalan (lewati lint SQL) — jalankan: supabase start"
    else
      step "supabase db lint"; bad "lint SQL GAGAL (lihat /tmp/supabase-lint.log)"; FAILED=1
    fi
  else
    warn "supabase CLI tidak ada — lewati lint SQL"
  fi
else
  warn "belum ada migrasi SQL di supabase/ — lewati"
fi

# ---------------------------------------------------------------------------
# 3b. Edge Function: periksa sintaks TypeScript (tanpa Deno/Supabase CLI)
#     Deno tidak selalu terpasang; esbuild cukup untuk menangkap salah tulis.
#     Ini bukan pengganti uji runtime, tetapi mencegah function yang tidak bisa
#     di-deploy masuk tanpa ketahuan.
# ---------------------------------------------------------------------------
if compgen -G "supabase/functions/*/index.ts" >/dev/null 2>&1; then
  if command -v npx >/dev/null 2>&1; then
    step "Edge Function (esbuild)"
    TSBAD=""
    for f in supabase/functions/*/index.ts; do
      if ! npx --yes esbuild@0.20.2 "$f" --loader:.ts=ts --format=esm --outfile=/dev/null >/tmp/esbuild.log 2>&1; then
        TSBAD="$TSBAD $f"
      fi
    done
    if [ -z "$TSBAD" ]; then
      ok "sintaks Edge Function valid"
    else
      bad "sintaks Edge Function GAGAL:$TSBAD (lihat /tmp/esbuild.log)"; FAILED=1
    fi
  else
    warn "npx tidak ada — lewati pemeriksaan Edge Function"
  fi
else
  warn "belum ada Edge Function — lewati"
fi

# ---------------------------------------------------------------------------
# 4. Design detector (impeccable) — hanya bila ada UI web/HTML; Compose = manual
# ---------------------------------------------------------------------------
if command -v node >/dev/null 2>&1 && ls .opencode/skills/impeccable/scripts/impeccable >/dev/null 2>&1; then
  if has_web; then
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
