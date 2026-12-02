#!/usr/bin/env bash
# D-23 Anthropic SDK device spike runner (C-04, C11). Run in the operator's Terminal with the Fold
# connected. The key is read from the Keychain into a local variable, passed only to
# `am instrument -e anthropicKey`, never printed, never in Gradle argv, the APK or git.
# Shell tracing is never enabled in this script.
# Exit 0 only when every spike test passed and the key prefix count in logcat is 0.
set -euo pipefail
cd "$(dirname "$0")/.."

ADB=/opt/homebrew/share/android-commandlinetools/platform-tools/adb
APP_ID=com.markxailabs.markora
TEST_CLASS=com.markxailabs.markora.spike.AnthropicSdkSpikeTest
APK=androidApp/build/outputs/apk/debug/androidApp-debug.apk
TEST_APK=androidApp/build/outputs/apk/androidTest/debug/androidApp-debug-androidTest.apk

main() {
  [ -x "$ADB" ] || { printf 'MISSING: adb at %s\n' "$ADB"; exit 1; }
  local devices
  devices=$("$ADB" devices | awk 'NR > 1 && $2 == "device"' | wc -l | tr -d ' ')
  [ "$devices" = 1 ] || { printf 'MISSING: exactly one adb device (found %s)\n' "$devices"; exit 1; }

  local api_key
  api_key=$(security find-generic-password -s markora-anthropic -a "$USER" -w 2>/dev/null) || {
    printf 'MISSING: Keychain item markora-anthropic (run: security add-generic-password -s markora-anthropic -a "$USER" -w)\n'
    exit 1
  }
  # adb shell re-parses the command line on the device: allow only the key alphabet.
  [[ "$api_key" =~ ^[A-Za-z0-9_-]{20,}$ ]] || { printf 'FAIL: Keychain value has an unexpected format\n'; exit 1; }
  local prefix=${api_key:0:12}

  scripts/gw :androidApp:assembleDebug :androidApp:assembleDebugAndroidTest
  "$ADB" install -r "$APK"
  "$ADB" install -r "$TEST_APK"

  local runner
  runner=$("$ADB" shell pm list instrumentation | tr -d '\r' \
    | awk -v t="(target=$APP_ID)" 'index($0, t) { sub(/^instrumentation:/, "", $1); print $1; exit }')
  [ -n "$runner" ] || { printf 'FAIL: no instrumentation targets %s\n' "$APP_ID"; exit 1; }
  printf 'RUNNER: %s\n' "$runner"

  "$ADB" logcat -c
  local out rc=0
  out=$("$ADB" shell am instrument -w -r -e class "$TEST_CLASS" -e anthropicKey "$api_key" "$runner" | tr -d '\r') || rc=$?
  unset api_key

  local logcat leaked
  logcat=$("$ADB" logcat -d)
  leaked=$(grep -cF -- "$prefix" <<<"$logcat" || true)

  if grep -qF -- "$prefix" <<<"$out"; then
    printf 'INSTRUMENTATION-OUTPUT: withheld (it contains the key prefix)\n'
    leaked=$((leaked + 1))
  else
    grep -E '^INSTRUMENTATION_(STATUS: (class|test)=|STATUS_CODE|RESULT|CODE|FAILED)|^(OK \(|FAILURES!!!|Tests run:)' <<<"$out" || true
  fi
  grep -E ' markora *: SPIKE ' <<<"$logcat" || true
  printf 'KEY-PREFIX-IN-LOGCAT: %s\n' "$leaked"

  if [ "$rc" -ne 0 ] || ! grep -qE '^OK \(' <<<"$out" \
    || grep -qE 'FAILURES!!!|INSTRUMENTATION_FAILED|INSTRUMENTATION_STATUS_CODE: -[1-4]' <<<"$out"; then
    printf 'SPIKE-RESULT: FAIL (instrumentation reported a failure)\n'
    exit 1
  fi
  if [ "$leaked" -gt 0 ]; then
    printf 'SPIKE-RESULT: FAIL (key prefix found)\n'
    exit 1
  fi
  printf 'SPIKE-RESULT: PASS\n'
}

main "$@"
