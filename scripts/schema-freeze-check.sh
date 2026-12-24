#!/usr/bin/env bash
# T-13 / C-03: a Room schema JSON that exists on origin/main is frozen. Fails when any such file
# (shared/schemas/**) differs in the working tree or is missing. Read-only git commands only.
# Exit: 0 clean, 1 changed (CHANGED: lines printed), 2 environment error (origin/main unknown).
# CI checks out with fetch-depth: 0 so origin/main exists.
set -euo pipefail
cd "$(dirname "$0")/.." || { echo "SCHEMA-FREEZE: error cd"; exit 2; }

if ! git rev-parse -q --verify origin/main >/dev/null; then
  echo "SCHEMA-FREEZE: error origin/main is not a known ref (fetch full history)"
  exit 2
fi

n=0
changed=0
files=$(git ls-tree -r --name-only origin/main -- shared/schemas)
for path in $files; do
  n=$((n + 1))
  if [ ! -f "$path" ] || ! git diff --quiet origin/main -- "$path"; then
    echo "CHANGED: $path"
    changed=1
  fi
done

if [ "$changed" -ne 0 ]; then
  echo "SCHEMA-FREEZE: FAIL a schema already on main was edited; bump the version and add a MigrationTest case"
  exit 1
fi
echo "schema-freeze: ok ($n frozen files)"
