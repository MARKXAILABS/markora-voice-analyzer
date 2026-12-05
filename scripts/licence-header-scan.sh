#!/usr/bin/env bash
# D-30: fails if any tracked or untracked (not ignored) text file carries copyleft licence text or an
# SPDX id (AGPL/GPL/LGPL family), including extension-less COPYING/LICENSE files and spellings like
# "GPLv3", "GPL v2", "LGPLv2.1" and "the GPL". Runs inside `check` as :licenceHeaderScan.
# Exit: 0 clean, 1 hits (printed, sorted by path then line), 2 error.
# Excluded: the two scanners whose own patterns are the trigger words (this file and
# tools/concentus-provenance.sh, the 01-08 vendored-Concentus check), and Markdown, where the
# planning and legal docs (THIRD_PARTY.md, .planning/) discuss the AGPL policy itself.
# Pitfall P2: git grep exits 0 on a match, 1 on none, >1 on error; no \b, so explicit bounds.
set -uo pipefail
cd "$(dirname "$0")/.." || { echo "LICENCE-HEADER-SCAN: error cd"; exit 2; }

out=$(git grep --untracked -n -I -i -E \
  -e '(^|[^[:alpha:]])agpl([^[:alpha:]]|$)' \
  -e 'affero' \
  -e 'GNU (Lesser |Library )?General Public License' \
  -e '(^|[^[:alpha:]])(a|l)?gpl[ -]?v?[0-9]' \
  -e '(^|[^[:alpha:]])the (a|l)?gpl([^[:alpha:]]|$)' \
  -- . ':!*.md' ':!scripts/licence-header-scan.sh' ':!tools/concentus-provenance.sh')
rc=$?
case $rc in
  0) printf '%s\n' "$out" | LC_ALL=C sort -t: -k1,1 -k2,2n
     echo "LICENCE-HEADER-SCAN: FAIL copyleft licence text found above"; exit 1 ;;
  1) echo "LICENCE-HEADER-SCAN: clean"; exit 0 ;;
  *) echo "LICENCE-HEADER-SCAN: error $rc"; exit 2 ;;
esac
