#!/usr/bin/env bash
# D-23 Anthropic SDK device spike runner (C-04, C11). Run in the operator's Terminal with the Fold
# connected. The key is read from the Keychain into a local variable and written over stdin into
# the app's private files/spike-key (the test deletes it on read; an EXIT trap deletes it too).
# Never in any argv: the device's adbd logs every shell command line, which leaked the key in
# 01-13 run 1 when it went through `am instrument -e`. Never printed, never in a Mac file, the APK
# or git. Shell tracing is never enabled in this script.
# Exit 0 only when every spike test passed and the key prefix count in logcat is 0.
# MARKORA_ADB overrides the adb path (used by scripts/test_run_sdk_spike.py with a fake adb).
set -euo pipefail
cd "$(dirname "$0")/.."

ADB=${MARKORA_ADB:-/opt/homebrew/share/android-commandlinetools/platform-tools/adb}
APP_ID=com.markxailabs.markora
TEST_CLASS=com.markxailabs.markora.spike.AnthropicSdkSpikeTest
APK=androidApp/build/outputs/apk/debug/androidApp-debug.apk
TEST_APK=androidApp/build/outputs/apk/androidTest/debug/androidApp-debug-androidTest.apk

# Lines of $2 containing the fixed string $1. The pattern reaches grep over a pipe (printf is a
# builtin, so no exec), never as an argument: an external command's argv is readable through ps.
count() { grep -cFf <(printf '%s\n' "$1") <<<"$2" || true; }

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
  # Sanity check: only the key alphabet (a wrong Keychain item fails here, before any device step).
  [[ "$api_key" =~ ^[A-Za-z0-9_-]{20,}$ ]] || { printf 'FAIL: Keychain value has an unexpected format\n'; exit 1; }
  local prefix=${api_key:0:12} suffix=${api_key: -12}

  scripts/gw :androidApp:assembleDebug :androidApp:assembleDebugAndroidTest
  "$ADB" install -r "$APK"
  "$ADB" install -r "$TEST_APK"

  local runner
  runner=$("$ADB" shell pm list instrumentation | tr -d '\r' \
    | awk -v t="(target=$APP_ID)" 'index($0, t) { sub(/^instrumentation:/, "", $1); print $1; exit }')
  [ -n "$runner" ] || { printf 'FAIL: no instrumentation targets %s\n' "$APP_ID"; exit 1; }
  printf 'RUNNER: %s\n' "$runner"

  # Delete the key file on any exit; set before the write.
  trap '"$ADB" shell "run-as $APP_ID rm -f files/spike-key"' EXIT
  "$ADB" logcat -b all -c
  # stdin only: the remote command line holds no secret, so adbd's log line holds none either.
  printf '%s' "$api_key" | "$ADB" shell -T "run-as $APP_ID sh -c 'umask 077; mkdir -p files; cat > files/spike-key'"
  unset api_key
  local out rc=0
  out=$("$ADB" shell am instrument -w -r -e class "$TEST_CLASS" "$runner" | tr -d '\r') || rc=$?

  # Same buffers as the clear above, nothing cleared in between. Counts only: never print the substrings.
  local logcat log_hits out_hits leaked
  logcat=$("$ADB" logcat -b all -d)
  log_hits=$(( $(count "$prefix" "$logcat") + $(count "$suffix" "$logcat") ))
  out_hits=$(( $(count "$prefix" "$out") + $(count "$suffix" "$out") ))
  leaked=$((log_hits + out_hits))
  if [ "$out_hits" -gt 0 ]; then
    printf 'INSTRUMENTATION-OUTPUT: withheld (it contains key text)\n'
  else
    grep -E '^INSTRUMENTATION_(STATUS: (class|test)=|STATUS_CODE|RESULT|CODE|FAILED)|^(OK \(|FAILURES!!!|Tests run:)' <<<"$out" || true
  fi
  if [ "$log_hits" -gt 0 ]; then
    printf 'LOGCAT-SPIKE-LINES: withheld (logcat contains key text)\n'
  else
    grep -E ' markora *: SPIKE ' <<<"$logcat" || true
  fi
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
