#!/usr/bin/env bash
# =============================================================================
#  scripts/push-workflows.sh — Tambahkan .github/workflows/ ke GitHub.
#
#  Dijalankan SEKALI setelah Anda membuat token GitHub dengan scope:
#      [x] repo
#      [x] workflow
#
#  Pemakaian:
#    1) Buat token: https://github.com/settings/tokens  (centang repo + workflow)
#    2) Jalankan:
#         bash scripts/push-workflows.sh
#       (tempel token saat diminta sebagai password; username = aamsetiana)
#
#  Script akan: menambahkan kembali workflows ke git, commit, lalu push.
# =============================================================================
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

if [ ! -d .github/workflows ]; then
  echo "✗ Folder .github/workflows tidak ditemukan." >&2
  exit 1
fi

echo "▸ Menambahkan .github/workflows/ ke git…"
git add -f .github/workflows

if git diff --cached --quiet; then
  echo "! Tidak ada perubahan workflows untuk di-commit."
else
  git commit -m "ci: tambahkan GitHub Actions (ci, release, maintenance)

Ditambahkan setelah token GitHub ber-scope 'workflow' tersedia." >/dev/null
  echo "✓ Commit dibuat."
fi

echo "▸ Push ke origin/main…"
# GIT_TERMINAL_PROMPT agar keychain/terminal meminta kredensial bila perlu.
git push origin main

echo "✓ Selesai. Cek: https://github.com/aamsetiana/PendeteksiAktivitasAnak/actions"
