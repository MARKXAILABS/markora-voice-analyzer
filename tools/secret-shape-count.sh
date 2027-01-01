#!/usr/bin/env bash
# C-01 secret-shape counts: tools/secret-shape-count.sh <label>=<path> [<label>=<path> ...]
# One line per target: "SECRETS <label> files=<n> hits=<m>" (directories recursive, binary files read as text,
# any path under a vault/audio/ directory skipped). Prints counts only: never a matched line, never a file name.
# Exit 0 clean; 1 any hit; 2 a MISSING path, an EMPTY target (no file scanned is never a pass), an UNREADABLE
# file, or bad usage. A symlink given as a target is followed. bash 3.2-safe (no arrays).
set -euo pipefail

# The patterns live only here, so tools/evidence.sh never sees them in argv: the shapes evidence.sh refuses,
# a bare 40-hex key among them (Deepgram's shape; bounded on both sides so a 64-hex content hash is not a hit,
# but a full commit hash is one), plus the token field names and Google's token and client-secret prefixes.
PATTERN='[Bb]earer |eyJ[A-Za-z0-9_-]{8,}\.|X-Amz-|Signature=|sk-ant-|Token [A-Za-z0-9]{20,}|refresh_token|access_token'
PATTERN="$PATTERN"'|ya29\.|1//[A-Za-z0-9_-]{20,}|GOCSPX-|(^|[^0-9A-Fa-f])[0-9A-Fa-f]{40}([^0-9A-Fa-f]|$)'

usage() {
  echo "usage: tools/secret-shape-count.sh <label>=<path> [<label>=<path> ...]" >&2
  exit 2
}
[ "$#" -ge 1 ] || usage

list=$(mktemp)
trap 'rm -f "$list"' EXIT
rc=0
for arg in "$@"; do
  case $arg in *=*) ;; *) usage ;; esac
  label=${arg%%=*}
  path=${arg#*=}
  if [ -z "$label" ] || [ -z "$path" ]; then usage; fi
  if [ ! -e "$path" ]; then
    echo "SECRETS $label MISSING"
    rc=2
    continue
  fi
  walk=0
  find -H "$path" -type f ! -path '*/vault/audio/*' -print0 >"$list" 2>/dev/null || walk=1
  files=$(tr -cd '\000' <"$list" | wc -c | tr -d ' ')
  if [ "$walk" -eq 0 ] && [ "$files" -eq 0 ]; then
    echo "SECRETS $label EMPTY"
    rc=2
    continue
  fi
  read_ok=0 hits=0
  if [ "$files" -gt 0 ]; then
    # grep's stderr names files: dropped. A file it cannot read prints no count line, so it shows as a shortfall.
    # LC_ALL=C: in a UTF-8 locale Apple's grep finds nothing on a line with a broken letter.
    out=$(LC_ALL=C xargs -0 grep -a -c -H -E -e "$PATTERN" -- <"$list" 2>/dev/null) || true
    read -r read_ok hits <<<"$(printf '%s\n' "$out" | awk -F: '/:[0-9]+$/ { n++; s += $NF } END { print n + 0, s + 0 }')"
  fi
  if [ "$walk" -ne 0 ] || [ "$read_ok" -lt "$files" ]; then
    echo "SECRETS $label UNREADABLE files=$files unreadable=$((files - read_ok))"
    rc=2
    continue
  fi
  echo "SECRETS $label files=$files hits=$hits"
  if [ "$hits" -gt 0 ] && [ "$rc" -eq 0 ]; then rc=1; fi
done
exit "$rc"
