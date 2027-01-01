#!/usr/bin/env bash
# The proof runner (03-CONTRACTS.md #c-13-runner): tools/proof/run.sh <run> <mode> [args]
# Installs the runner for this run with Gradle, then starts it with plain java, so a long run does not hold Gradle.
# MARKORA_PROOF_INSTALLED=1 starts what is installed for this run already (detach.py sets it for a restart).
# Mode `key` is for the operator alone: it asks for the Deepgram key without showing it.
# Only the runner writes to stdout. The last line is exec, so the process that ends or is killed is the runner itself.
set -euo pipefail
run=${1:-}
if ! [[ "$run" =~ ^[A-Za-z0-9][A-Za-z0-9_-]{0,39}$ ]] || [ -z "${2:-}" ]; then
  echo "usage: tools/proof/run.sh <run> key|key-check|transcribe <file> [language]|real-short|status|billing <file> [cut|dropped|stalled]|usage|speed <file>|golden <copy>|long <file> <layout>|report <judged run> <layout> [rebuilt run]|rebuild <other run>" >&2
  echo "       <run> is a name of letters, digits, - and _" >&2
  exit 2
fi
root=$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)
: "${JAVA_HOME:=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home}" # as in scripts/gw
export JAVA_HOME
if [ ! -x "$JAVA_HOME/bin/java" ]; then
  echo "MISSING: JDK 21 (expected $JAVA_HOME/bin/java; run: brew install openjdk@21)" >&2
  exit 1
fi
lib="$root/desktopApp/build/proof-runner/$run/lib"
if [ "${MARKORA_PROOF_INSTALLED:-}" != 1 ]; then
  [ -t 2 ] && echo "Building the runner. This can take a minute." >&2
  "$root/scripts/gw" -q :desktopApp:proofRunnerInstall "-PproofRun=$run" </dev/null >&2
elif [ ! -f "$lib/proof-runner-classes.jar" ]; then
  echo "MISSING: no installed runner for the run $run" >&2
  exit 1
fi
# No Dock icon, no window, no focus.
exec "$JAVA_HOME/bin/java" -Dapple.awt.UIElement=true -Djava.awt.headless=true \
  -cp "$lib/*" com.markxailabs.markora.desktop.transcribe.ProofRunnerKt "$@"
