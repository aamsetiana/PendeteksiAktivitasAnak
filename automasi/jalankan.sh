#!/usr/bin/env bash
# =============================================================================
#  automasi/jalankan.sh — Build & pasang aplikasi tanpa Android Studio
#
#  Pemakaian:
#    bash automasi/jalankan.sh                     # build kedua aplikasi
#    bash automasi/jalankan.sh anak                # build + pasang app-child
#    bash automasi/jalankan.sh orangtua            # build + pasang app-parent
#    bash automasi/jalankan.sh keduanya            # build + pasang kedua APK
#    bash automasi/jalankan.sh emulator            # nyalakan emulator saja
#    bash automasi/jalankan.sh emulator anak       # nyalakan emulator lalu pasang
#
#  Butuh: JDK 17 dan Android SDK (platform-tools + emulator).
#  Skrip ini TIDAK butuh Android Studio. Bila Android Studio terpasang, JDK-nya
#  dipakai sebagai cadangan — bukan keharusan.
# =============================================================================
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

GREEN="\033[0;32m"; YELLOW="\033[1;33m"; RED="\033[0;31m"; BLUE="\033[0;34m"; NC="\033[0m"
say()  { echo -e "${BLUE}▸${NC} $*"; }
ok()   { echo -e "${GREEN}✓${NC} $*"; }
warn() { echo -e "${YELLOW}!${NC} $*"; }
fail() { echo -e "${RED}✗${NC} $*"; exit 1; }

# --- Siapkan JAVA_HOME & ANDROID_HOME (sumber yang sama dengan build manual) ---
# shellcheck source=/dev/null
. "$ROOT/automasi/env.sh"

command -v java >/dev/null 2>&1 || fail "Java tidak ditemukan. Pasang JDK 17: brew install --cask temurin@17"
command -v adb  >/dev/null 2>&1 || ADB="$ANDROID_HOME/platform-tools/adb" || true
ADB="${ADB:-$ANDROID_HOME/platform-tools/adb}"
EMULATOR="$ANDROID_HOME/emulator/emulator"

# --- Argumen ---
MODE="${1:-build}"
TARGET="${2:-}"

nyalakan_emulator() {
  [ -x "$EMULATOR" ] || fail "Emulator tidak ada di $EMULATOR — pasang lewat SDK Manager."

  if "$ADB" devices | grep -q "^emulator.*device$"; then
    ok "Emulator sudah berjalan"
    return
  fi

  # Ambil AVD pertama yang tersedia.
  local avd
  avd="$("$EMULATOR" -list-avds 2>/dev/null | head -1)"
  [ -n "$avd" ] || fail "Belum ada AVD. Buat dulu: sdkmanager + avdmanager, atau lewat Android Studio sekali saja."

  say "Menyalakan emulator '$avd'…"
  # -no-snapshot penting: tanpa ini emulator sering gagal boot.
  nohup "$EMULATOR" -avd "$avd" -no-snapshot -no-boot-anim -no-audio \
    -gpu swiftshader_indirect -memory 2048 > /tmp/penjaga-emulator.log 2>&1 &

  say "Menunggu boot (bisa 30–60 detik)…"
  "$ADB" wait-for-device
  local i
  for i in $(seq 1 90); do
    if [ "$("$ADB" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ]; then
      ok "Emulator siap"
      return
    fi
    sleep 2
  done
  fail "Emulator tidak selesai boot. Lihat /tmp/penjaga-emulator.log"
}

pasang() {
  local modul="$1" paket="$2" nama="$3"
  local apk="$modul/build/outputs/apk/debug/$modul-debug.apk"
  [ -f "$apk" ] || fail "APK tidak ditemukan: $apk (build dulu)"

  "$ADB" devices | grep -q "device$" || fail "Tidak ada perangkat/emulator terhubung. Jalankan: bash automasi/jalankan.sh emulator"
  say "Memasang $nama…"
  "$ADB" install -r "$apk" > /dev/null
  "$ADB" shell am start -n "$paket/.MainActivity" > /dev/null 2>&1 || true
  ok "$nama terpasang & dibuka"
}

build() {
  say "Membangun APK debug…"
  ./gradlew :app-child:assembleDebug :app-parent:assembleDebug
  ok "APK siap:"
  ls -lh app-child/build/outputs/apk/debug/app-child-debug.apk \
         app-parent/build/outputs/apk/debug/app-parent-debug.apk | awk '{print "   " $9 " (" $5 ")"}'
}

case "$MODE" in
  emulator)
    nyalakan_emulator
    [ -n "$TARGET" ] && { build; pasang_target "$TARGET"; }
    ;;
  anak|child)
    build; pasang app-child id.penjagaanak.child "Aplikasi anak"
    ;;
  orangtua|parent)
    build; pasang app-parent id.penjagaanak.parent "Aplikasi orang tua"
    ;;
  keduanya|both)
    build
    pasang app-child id.penjagaanak.child "Aplikasi anak"
    pasang app-parent id.penjagaanak.parent "Aplikasi orang tua"
    ;;
  build)
    build
    ;;
  *)
    fail "Perintah tidak dikenal: $MODE. Pakai: build | anak | orangtua | keduanya | emulator"
    ;;
esac

# Dipakai hanya oleh mode 'emulator <target>'.
pasang_target() {
  case "$1" in
    anak|child)     pasang app-child id.penjagaanak.child "Aplikasi anak" ;;
    orangtua|parent) pasang app-parent id.penjagaanak.parent "Aplikasi orang tua" ;;
    *) fail "Target tidak dikenal: $1" ;;
  esac
}
