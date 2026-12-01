#!/usr/bin/env bash
# Idempotent Mac toolchain check (D-20, C-04): prints what it finds, installs only missing SDK
# packages, and writes local.properties (gitignored) when it is absent or different.
set -euo pipefail
cd "$(dirname "$0")/.."

export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home}"
SDK=/opt/homebrew/share/android-commandlinetools

if [ ! -x "$JAVA_HOME/bin/java" ]; then
  echo "MISSING: JDK 21 at $JAVA_HOME (run: brew install openjdk@21; fallback: the temurin@21 cask, an operator step)" >&2
  exit 1
fi
"$JAVA_HOME/bin/java" -version 2>&1 | head -1
echo "ANDROID SDK: $SDK"

command -v sdkmanager >/dev/null || { echo "MISSING: sdkmanager (brew install --cask android-commandlinetools)" >&2; exit 1; }
sdkmanager --sdk_root="$SDK" "platforms;android-37.1" "build-tools;36.0.0" "platform-tools" >/dev/null

"$SDK/platform-tools/adb" version | head -1
for t in ffmpeg uv; do
  command -v "$t" >/dev/null || { echo "MISSING: $t (brew install $t)" >&2; exit 1; }
done
ffmpeg -version | head -1
uv --version | head -1

want="sdk.dir=$SDK"
if [ "$(cat local.properties 2>/dev/null || true)" != "$want" ]; then
  printf '%s\n' "$want" > local.properties
  echo "local.properties: written"
else
  echo "local.properties: unchanged"
fi
