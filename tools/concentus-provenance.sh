#!/usr/bin/env bash
# 01-08 Concentus provenance re-check (orchestrator ruling 3). Run from the repo root; read-only.
# Proves desktopApp/src/jvmMain/java/org/concentus is byte-identical to upstream lostromb/concentus at
# the pinned commit (blob ids from the GitHub tree API), LICENSE included, and that the plan's
# GPL-word grep over it is empty. Prints counts and verdict lines only.
#   tools/concentus-provenance.sh pom       licence and SCM block of the Maven 1.0.2 POM
#   tools/concentus-provenance.sh vendored  identity + LICENSE + GPL-word checks (default)
set -uo pipefail
if [ "${1:-vendored}" = pom ]; then
  curl -sSf https://repo1.maven.org/maven2/io/github/jaredmdobson/concentus/1.0.2/concentus-1.0.2.pom \
    | sed -n '/<licenses>/,/<\/scm>/p'
  exit
fi
SHA=9edc8dcd3ae9f3fa4793c03ff3caeaec1add42c5
DIR=desktopApp/src/jvmMain/java/org/concentus
PFX=Java/Concentus/src/main/java/org/concentus/
up=$(mktemp) loc=$(mktemp)
trap 'rm -f "$up" "$loc"' EXIT

gh api "repos/lostromb/concentus/git/trees/$SHA?recursive=1" \
  --jq ".tree[] | select(.type==\"blob\") | select(.path|startswith(\"$PFX\")) | \"\(.sha) \(.path|ltrimstr(\"$PFX\"))\"" \
  | sort >"$up" || { echo "ERROR: tree API"; exit 2; }
for f in "$DIR"/*.java; do echo "$(git hash-object "$f") $(basename "$f")"; done | sort >"$loc"
if [ -s "$up" ] && diff -q "$up" "$loc" >/dev/null; then
  echo "VENDORED-IDENTICAL upstream_files=$(wc -l <"$up" | tr -d ' ') vendored_files=$(wc -l <"$loc" | tr -d ' ')"
else
  echo "VENDORED-MISMATCH differing_lines=$(diff "$up" "$loc" | grep -c '^[<>]')"; exit 1
fi

lic=$(gh api "repos/lostromb/concentus/contents/LICENSE?ref=$SHA" --jq .sha) || { echo "ERROR: contents API"; exit 2; }
if [ "$lic" = "$(git hash-object "$DIR/LICENSE")" ]; then echo "LICENSE-IDENTICAL-TO-UPSTREAM"; else echo "LICENSE-MISMATCH"; exit 1; fi

# git grep: 0 = match (FAIL), 1 = no match (PASS), >1 = error (P2)
git grep --untracked -n -i -E 'agpl|affero|GNU General Public License|SPDX-License-Identifier:[[:space:]]*(A?GPL|LGPL)' -- "$DIR"
case $? in
  1) echo "GPL-WORD-SCAN: no match (PASS)" ;;
  0) echo "GPL-WORD-SCAN: MATCH (FAIL)"; exit 1 ;;
  *) echo "GPL-WORD-SCAN: error"; exit 2 ;;
esac
