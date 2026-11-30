# automasi/env.sh — Sumberkan (. automasi/env.sh) untuk menyiapkan PATH/JAVA_HOME,
# Android SDK, dan graphify. Membuat build Gradle berjalan tanpa setup manual.
# Aman disumber di bash/zsh; no-op bila alat tidak ada.

# graphify & uv
export PATH="$HOME/.local/bin:$PATH"

# --- JAVA_HOME (butuh JDK 17 untuk AGP) ---
if [ -z "${JAVA_HOME:-}" ] || [ ! -x "${JAVA_HOME}/bin/java" ]; then
  for candidate in \
    "$HOME/.local/jdks/jdk-17-home" \
    "/Applications/Android Studio.app/Contents/jbr/Contents/Home" \
    "$(/usr/libexec/java_home -v 17 2>/dev/null || true)"; do
    if [ -n "$candidate" ] && [ -x "$candidate/bin/java" ]; then
      export JAVA_HOME="$candidate"
      break
    fi
  done
fi
[ -n "${JAVA_HOME:-}" ] && export PATH="$JAVA_HOME/bin:$PATH"

# --- Android SDK (local.properties menang; fallback ke lokasi umum) ---
if [ -z "${ANDROID_HOME:-}" ] && [ -z "${ANDROID_SDK_ROOT:-}" ]; then
  for sdk in "$HOME/Library/Android/sdk" "$HOME/Android/Sdk"; do
    if [ -d "$sdk" ]; then export ANDROID_HOME="$sdk"; break; fi
  done
fi
[ -n "${ANDROID_HOME:-}" ] && export ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-$ANDROID_HOME}"

# Pastikan local.properties menunjuk SDK bila belum ada (untuk build Gradle lokal).
if [ ! -f local.properties ] && [ -n "${ANDROID_HOME:-}" ]; then
  printf 'sdk.dir=%s\n' "$ANDROID_HOME" > local.properties
fi
