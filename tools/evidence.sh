#!/usr/bin/env bash
# C-01 evidence capture: tools/evidence.sh <evidence-file> "<claim>" -- <command> [args...]
# Appends claim, UTC, git SHA, argv, verbatim output (last 200 lines) and exit=<code>.
# Exits with the command's code; exits 3 without touching the file if the block holds a secret pattern.
set -uo pipefail

if [ "$#" -lt 4 ] || [ "$3" != "--" ]; then
  echo "usage: tools/evidence.sh <evidence-file> \"<claim>\" -- <command> [args...]" >&2
  exit 2
fi
file=$1 claim=$2
shift 3

out=$(mktemp) block=$(mktemp)
trap 'rm -f "$out" "$block"' EXIT

"$@" >"$out" 2>&1
rc=$?

sha=$(git rev-parse --short HEAD 2>/dev/null || echo nogit)
[ -n "$(git status --porcelain 2>/dev/null)" ] && sha="$sha-dirty"
n=$(awk 'END { print NR }' "$out")

{
  printf '### %s\n- utc: %s\n- git: %s\n\n$ %s\n\n```text\n' "$claim" "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "$sha" "$*"
  [ "$n" -gt 200 ] && printf '[... %d lines elided ...]\n' "$((n - 200))"
  tail -n 200 "$out"
  [ -s "$out" ] && [ -n "$(tail -c 1 "$out")" ] && echo
  printf '```\nexit=%d\n\n' "$rc"
} >"$block"

# D-22 public repo: never record the operator's home path; rewrite it to ~ (claim, argv and output).
# ponytail: literal match on $HOME only; other identifying strings are the 01-14 privacy scan's job.
tmp=$(mktemp); HOME_LIT=$HOME awk '{ while ((i = index($0, ENVIRON["HOME_LIT"])) > 0) $0 = substr($0, 1, i - 1) "~" substr($0, i + length(ENVIRON["HOME_LIT"])); print }' "$block" >"$tmp" && mv "$tmp" "$block"

# Scan the whole block (claim and argv too, not just output) before the evidence file is touched. The last shape is a bare Deepgram key,
# as in tools/secret-shape-count.sh. A full commit hash looks the same, so evidence names a commit by 12 characters.
# Bytes, not letters (LC_ALL=C): in a UTF-8 locale Apple's grep finds nothing on a line with a broken letter.
if LC_ALL=C grep -a -qE 'Bearer |eyJ[A-Za-z0-9_-]{8,}\.|X-Amz-|Signature=|sk-ant-|Token [A-Za-z0-9]{20,}|(^|[^0-9A-Fa-f])[0-9A-Fa-f]{40}([^0-9A-Fa-f]|$)' "$block"; then
  echo "evidence.sh: REFUSED — output matches a C-01 secret pattern (a full commit hash does too: use 12 characters); nothing written to $file" >&2
  exit 3
fi

mkdir -p "$(dirname "$file")"
cat "$block" >>"$file"
exit "$rc"
