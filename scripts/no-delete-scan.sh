#!/usr/bin/env bash
# C-16 / D-14 layer 3 / T-08: no code path in a main source set may delete, truncate, replace, trash or
# rename user data, call a Plaud write tool or ask for a write scope. Runs inside `check` as :noDeleteScan;
# scripts/test_no_delete_scan.py (:noDeleteScanSelfTest) plants every banned form and proves it fails.
#
# Scope: tracked + untracked-not-ignored files of the main source sets (shared/src/*Main*,
# androidApp/src/main, desktopApp/src/*Main*) minus the vendored Concentus and Sonic decoders. The globs
# use git's :(glob) magic so `*` never crosses a `/`: plain `shared/src/*Main*` would also scan a test
# file whose name contains "Main". Lines whose first non-space characters are `//` or `*` are comments.
# SQL keywords match in any case, and `INSERT OR REPLACE` / `REPLACE INTO` are banned too: SQLite's REPLACE
# deletes the conflicting row without firing DELETE triggers (recursive_triggers is off), so it would
# bypass the no_delete_* triggers (C-03).
# Any `Files.move` / Kotlin `moveTo` and any `overwrite = true` (copyTo/moveTo) is banned as well, so VaultFs
# stays the only file that moves bytes (C-04) and nothing replaces an existing file through Kotlin's io API.
#
# A hit is allowed only by an inline `// no-delete-allow: <site-id>` marker on the hit line, where
# scripts/no-delete-allowlist.txt registers `<site-id> <repo-relative path> <marker count>`.
# Fails (exit 1) on:  UNMARKED <path>:<line>     a hit without a marker
#                     FOREIGN <site-id> <path>   a marker whose site-id is unregistered or registered
#                                                to another file
#                     STALE <site-id>            a registered file whose marked-hit count differs
# A registered file that does not exist yet prints PENDING <site-id> and does not fail (02-18 asserts 0).
# Exit: 0 clean, 1 hit (printed), 2 usage/environment error. bash 3.2-safe. Pitfall P2: git grep exits 0
# on a match, 1 on none, >1 on error.
set -uo pipefail
cd "$(dirname "$0")/.." || { echo "no-delete: error cd"; exit 2; }

ALLOW=scripts/no-delete-allowlist.txt
[ -f "$ALLOW" ] || { echo "no-delete: error missing $ALLOW"; exit 2; }

hits=$(git grep --untracked -n -I -E \
  -e '\.delete\(' \
  -e 'deleteIfExists' \
  -e 'Files\.delete' \
  -e 'deleteRecursively' \
  -e 'deleteOnExit' \
  -e 'TRUNCATE_EXISTING' \
  -e 'setLength\(' \
  -e 'REPLACE_EXISTING' \
  -e 'ATOMIC_MOVE' \
  -e 'Files\.move\(' \
  -e '\.moveTo\(' \
  -e 'overwrite[[:space:]]*=[[:space:]]*true' \
  -e 'renameTo\(' \
  -e '@Delete([^A-Za-z]|$)' \
  -e '[Dd][Ee][Ll][Ee][Tt][Ee][[:space:]]+[Ff][Rr][Oo][Mm]' \
  -e '[Dd][Rr][Oo][Pp][[:space:]]+([Tt][Aa][Bb][Ll][Ee]|[Tt][Rr][Ii][Gg][Gg][Ee][Rr]|[Ii][Nn][Dd][Ee][Xx])' \
  -e '[Oo][Rr][[:space:]]+[Rr][Ee][Pp][Ll][Aa][Cc][Ee]|[Rr][Ee][Pp][Ll][Aa][Cc][Ee][[:space:]]+[Ii][Nn][Tt][Oo]' \
  -e 'OnConflictStrategy\.REPLACE' \
  -e 'clearAllTables' \
  -e 'fallbackToDestructiveMigration' \
  -e 'deleteDatabase' \
  -e 'deleteDocument' \
  -e 'createDeleteRequest' \
  -e 'createTrashRequest' \
  -e 'HttpMethod\.Delete' \
  -e '"DELETE"' \
  -e "trashed[\"']?[[:space:]]*(:|=|to)[[:space:]]*true" \
  -e 'drive\.readonly' \
  -e 'trash_nodes|update_content|trim_recording|rename_node|move_nodes|create_folder|restore_nodes|create_share_link|revoke_share_link' \
  -e 'files-write|share-write' \
  -- ':(glob)shared/src/*Main*/**' 'androidApp/src/main' ':(glob)desktopApp/src/*Main*/**' \
     ':(exclude)desktopApp/src/jvmMain/java/org/concentus' ':(exclude)desktopApp/src/jvmMain/java/sonic')
rc=$?
case $rc in
  0|1) ;;
  *) echo "no-delete: error git grep $rc"; exit 2 ;;
esac

# The registered count is compared with the number of marked HIT lines in that file: a marker left on a
# line that is no longer a hit (or on a comment line) counts for nothing, so the entry shows as STALE.
counts=""
while read -r site path n extra; do
  case "$site" in ''|'#'*) continue ;; esac
  if [ -z "${n:-}" ] || [ -n "${extra:-}" ]; then echo "no-delete: error malformed allowlist row: $site"; exit 2; fi
  if [ -f "$path" ]; then counts="$counts$site $path $n present"$'\n'
  else counts="$counts$site $path $n missing"$'\n'; fi
done < "$ALLOW"

printf '%s\n' "$hits" | NO_DELETE_REG="$counts" awk '
  BEGIN {
    nreg = split(ENVIRON["NO_DELETE_REG"], rows, "\n")
    for (i = 1; i <= nreg; i++) {
      if (rows[i] == "") continue
      split(rows[i], f, " ")
      if (f[1] in path) { print "no-delete: error duplicate site " f[1]; err = 1 }
      path[f[1]] = f[2]; want[f[1]] = f[3] + 0; state[f[1]] = f[4]; got[f[1]] = 0
    }
  }
  $0 == "" { next }
  {
    c1 = index($0, ":"); p = substr($0, 1, c1 - 1); rest = substr($0, c1 + 1)
    c2 = index(rest, ":"); ln = substr(rest, 1, c2 - 1); text = substr(rest, c2 + 1)
    t = text; sub(/^[ \t]+/, "", t)
    if (substr(t, 1, 2) == "//" || substr(t, 1, 1) == "*") next
    if (match(text, /\/\/ no-delete-allow: [A-Za-z0-9._-]+/)) {
      site = substr(text, RSTART + 20, RLENGTH - 20)
      if (!(site in path) || path[site] != p) { print "FOREIGN " site " " p; bad = 1; next }
      got[site]++; allowed++
      next
    }
    print "UNMARKED " p ":" ln; bad = 1
  }
  END {
    if (err) exit 2
    for (s in path) {
      if (state[s] == "missing") { print "PENDING " s; pending++; continue }
      if (got[s] != want[s]) { print "STALE " s; bad = 1 }
    }
    if (bad) { print "no-delete: FAIL banned form above (C-16); see scripts/no-delete-allowlist.txt"; exit 1 }
    printf "no-delete: ok (%d allowed hits, %d pending)\n", allowed, pending
  }
'
