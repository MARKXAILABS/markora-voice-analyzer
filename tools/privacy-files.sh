#!/usr/bin/env bash
# T-17: the quick privacy check of a task's own files: tools/privacy-files.sh (no arguments, from any folder of the repo).
# Reads every file that differs from the merge base with origin/main, committed, staged or not, and every untracked file
# that git does not ignore. The staged copy is read beside the one on disk, because that copy is what a commit takes.
# The classes, the patterns and the allow-list are those of scripts/privacy-scan.sh, taken out of it on every run, so they
# have one home. That scan reads every commit and runs before a push and in CI; this one sees a leak before the commit.
# Prints `HIT <class> files:<path>:<line>`, never the matched text, and `PRIVACY-FILES hits=<n> files=<m>`.
# Exit: 0 clean, 1 any hit, 2 nothing could be checked: usage, not a repo, no merge base, no changed file, no pattern.
set -uo pipefail

die() { echo "privacy-files: $*" >&2; exit 2; }

[ "$#" -eq 0 ] || die "usage: tools/privacy-files.sh (no arguments)"
scan="$(cd "$(dirname "$0")/.." && pwd)/scripts/privacy-scan.sh"
[ -f "$scan" ] || die "scripts/privacy-scan.sh is missing"
root=$(git rev-parse --show-toplevel 2>/dev/null) || die "not a git repository"
cd "$root" || die "cannot enter the repo root"

unset CLASSES
unset -f patterns report
eval "$(awk '/^CLASSES=/ { print } /^(patterns|report)\(\) \{/, /^}/ { print }' "$scan")"
if [ -z "${CLASSES:-}" ] || ! declare -F patterns >/dev/null || ! declare -F report >/dev/null; then
  die "no patterns found in scripts/privacy-scan.sh"
fi

hits=$(mktemp) && names=$(mktemp) || die "mktemp failed"
trap 'rm -f "$hits" "$names"' EXIT

base=$(git merge-base origin/main HEAD 2>/dev/null) || die "no merge base with origin/main"
{ git diff -z --name-only --no-renames --diff-filter=d "$base" -- &&
  git diff -z --name-only --no-renames --diff-filter=d --cached "$base" -- &&
  git ls-files -z --others --exclude-standard; } >"$names" || die "cannot list the changed files"
files=()
while IFS= read -r -d '' f; do files+=("$f"); done < <(LC_ALL=C sort -zu "$names")
[ "${#files[@]}" -gt 0 ] || die "no changed file"

for c in $CLASSES; do
  P=()
  patterns "$c"
  [ "${#P[@]}" -gt 0 ] || die "no pattern for the class $c"
  # A tracked file may have an ignored name, hence --no-exclude-standard; -a, -P and LC_ALL as in the scan itself.
  for where in "--untracked --no-exclude-standard" --cached; do
    # shellcheck disable=SC2086
    out=$(LC_ALL=C git --literal-pathspecs grep $where -a -n -o -P "${P[@]}" -- "${files[@]}"); rc=$?
    [ "$rc" -le 1 ] || die "git grep failed (class $c)"
    [ -z "$out" ] || printf '%s\n' "$out" | report "$c" files || die "cannot read the matches (class $c)"
  done
done

LC_ALL=C sort -u "$hits"
n=$(LC_ALL=C sort -u "$hits" | awk 'END { print NR }')
echo "PRIVACY-FILES hits=$n files=${#files[@]}"
[ "$n" -eq 0 ]
