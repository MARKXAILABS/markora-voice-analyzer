#!/usr/bin/env bash
# D-22 publication gate: scripts/privacy-scan.sh (no arguments, run inside the repo).
# Scans the tracked working tree, the tree of every commit in `git rev-list --all` (binary blobs
# included, read as text), every commit's message and author/committer identity, and every annotated
# tag object (tagger line and message) for: the operator home path, e-mail addresses outside the
# allow-list, Indian and international phone numbers, and value-bearing C-01 token shapes.
# Prints only `HIT <class> <rev12|worktree>:<path|message|identity|tag>:<line>` and a final
# `PRIVACY-SCAN hits=<n> revs=<n>`; never the matched text.
# Exit: 0 clean, 1 any hit, 2 usage / not a git repo / git error.
# ponytail: re-greps every commit's full tree (fine at this repo's size); switch to scanning
# `git log -p --all` diffs if it gets slow. Paths containing `:` are not supported. UTF-16 text
# (NUL between every ASCII byte) is not matched; add an iconv pass if such files ever get committed.
set -uo pipefail

die() { echo "privacy-scan: $*" >&2; exit 2; }

[ "$#" -eq 0 ] || die "usage: scripts/privacy-scan.sh (no arguments)"
git rev-parse --git-dir >/dev/null 2>&1 || die "not a git repository"
cd "$(git rev-parse --show-toplevel)" || die "cannot enter the repo root"

CLASSES="home email phone-in phone-intl token"

# Sets P to the -e arguments of one class (ERE syntax that PCRE reads the same way).
patterns() {
  case $1 in
    # macOS paths are case-insensitive, so match /users/ too; plus Windows C:\Users\<name>.
    home) P=(-e '/[Uu][Ss][Ee][Rr][Ss]/[A-Za-z0-9._-]+'
             -e '[A-Za-z]:\\[Uu][Ss][Ee][Rr][Ss]\\[A-Za-z0-9._-]+') ;;
    email) P=(-e '[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}') ;;
    # Indian mobile: optional +91 / 91 / trunk 0, then 10 digits from [6-9] as 5-5, 3-3-4 or contiguous.
    phone-in) P=(-e '(^|[^0-9A-Za-z+/=_.-])(\+?91[ -]?|0)?[6-9][0-9]{2}([0-9]{2}[ -]?[0-9]{5}|[ -]?[0-9]{3}[ -]?[0-9]{4})([^0-9A-Za-z/_-]|$)') ;;
    phone-intl) P=(-e '(^|[^0-9A-Za-z])\+[1-9][0-9]{0,3}([ -]?[0-9]){7,12}([^0-9]|$)'
                   -e '(^|[^0-9A-Za-z])\(?[0-9]{3}\)?[ -][0-9]{3}-[0-9]{4}([^0-9]|$)') ;;
    token) P=(-e 'Bearer [A-Za-z0-9._~+/=-]{20,}'
              -e 'eyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}'
              -e 'X-Amz-(Signature|Credential)=[A-Za-z0-9%/_-]{16,}'
              -e 'Signature=[A-Za-z0-9%/+_-]{16,}'
              -e 'sk-ant-[A-Za-z0-9_-]{20,}'
              -e 'Token [A-Za-z0-9]{20,}') ;;
  esac
}

hits=$(mktemp) || die "mktemp failed"
trap 'rm -f "$hits"' EXIT

# stdin: `path:line:match` (or `line:match` when where= is set). Drops allow-listed matches and
# appends `HIT ...` lines (no match text) to $hits.
report() { # <class> <rev label> [where]
  awk -v c="$1" -v rev="$2" -v where="${3:-}" '
    function allowed(m) {
      # The two exact lowercase matches are REST API URL paths in planning docs, not home directories:
      # GitHub (gh api /users/<public org>/...) and the Plaud partner API (/open/partner/users/access-token).
      if (c == "home") return tolower(m) == "/users/shared" || m == "/users/access-token" || m == "/users/MARKXAILABS"
      if (c == "email") return m ~ /@users\.noreply\.github\.com$/ || m == "noreply@github.com" ||
                               m == "noreply@anthropic.com" || m ~ /@example\.(com|org|net)$/
      # The phase-1 code review (WR-01) quotes the synthetic sequential and 555-01xx examples it planted;
      # allowed only in that one file, so the same digits anywhere else still hit.
      if (c ~ /^phone-/ && path == ".planning/phases/01-proof-gates-and-scaffold/01-REVIEW.md") {
        d = m; gsub(/[^0-9]/, "", d)
        s = "98765" "43210"  # split so this file does not match itself
        return d == s || d == "0" s || d == "91" s || d == "415" "555" "0123"
      }
      return 0
    }
    {
      if (where != "") { path = where; rest = $0 }
      else { i = index($0, ":"); path = substr($0, 1, i - 1); rest = substr($0, i + 1) }
      j = index(rest, ":"); ln = substr(rest, 1, j - 1); m = substr(rest, j + 1)
      if (!allowed(m)) print "HIT " c " " rev ":" path ":" ln
    }' >>"$hits"
}

scan_tree() { # [rev]
  local label=worktree rev=${1:-} c out rc
  [ -n "$rev" ] && label=${rev:0:12}
  for c in $CLASSES; do
    patterns "$c"
    # -a reads binary blobs as text; -P because POSIX regexec stops at the first NUL byte. LC_ALL=C keeps
    # PCRE out of UTF mode (binary data is not valid UTF-8). A git without PCRE exits 128: fail closed.
    out=$(LC_ALL=C git grep -a -n -o -P "${P[@]}" ${rev:+"$rev"} --); rc=$?
    [ "$rc" -le 1 ] || die "git grep failed (class $c, $label)"
    [ -n "$out" ] || continue
    [ -n "$rev" ] && out=$(printf '%s\n' "$out" | cut -c "$((${#rev} + 2))-")
    printf '%s\n' "$out" | report "$c" "$label"
  done
}

scan_text() { # <rev> <where> <text>
  local c out rc
  for c in $CLASSES; do
    patterns "$c"
    out=$(printf '%s\n' "$3" | grep -n -o -E "${P[@]}"); rc=$?
    [ "$rc" -le 1 ] || die "grep failed (class $c)"
    [ -n "$out" ] && printf '%s\n' "$out" | report "$c" "${1:0:12}" "$2"
  done
}

revs=$(git rev-list --all) || die "git rev-list failed"
scan_tree
n=0
for rev in $revs; do
  n=$((n + 1))
  scan_tree "$rev"
  msg=$(git log -1 --format=%B "$rev") || die "git log failed ($rev)"
  ident=$(git log -1 --format='%an <%ae>%n%cn <%ce>' "$rev") || die "git log failed ($rev)"
  scan_text "$rev" message "$msg"
  scan_text "$rev" identity "$ident"
done
# Annotated tags are separate objects that rev-list never yields: scan the raw tag object.
tags=$(git for-each-ref --format='%(objecttype) %(objectname)' refs/tags) || die "git for-each-ref failed"
for tag in $(printf '%s\n' "$tags" | awk '$1 == "tag" { print $2 }'); do
  body=$(git cat-file -p "$tag") || die "git cat-file failed ($tag)"
  scan_text "$tag" tag "$body"
done

cat "$hits"
h=$(awk 'END { print NR }' "$hits")
echo "PRIVACY-SCAN hits=$h revs=$n"
[ "$h" -eq 0 ]
