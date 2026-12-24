#!/usr/bin/env bash
# C-01 evidence reader: tools/evidence-block.sh <evidence-file> "<claim>"
# Prints the output lines of the LAST tools/evidence.sh block whose heading is exactly "### <claim>", then
# EXIT=<rc> from that block's exit= line. Exits 1 (message on stderr) when no complete block matches.
# Gates read it into a variable and test it with here-strings, never through a pipe. bash 3.2-safe.
set -euo pipefail

if [ "$#" -ne 2 ]; then
  echo "usage: tools/evidence-block.sh <evidence-file> \"<claim>\"" >&2
  exit 2
fi
file=$1
if [ ! -f "$file" ]; then
  echo "evidence-block.sh: no evidence file: $file" >&2
  exit 1
fi

# The claim goes through ENVIRON (not -v) so backslashes stay literal, and is compared with ==, never as a regex.
# A block: "### <claim>" heading, a ```text fence, the output, the closing ``` fence, then exit=<n>. The fence is
# only closed by a ``` line directly followed by exit=<n>, so an output line that is itself ``` (or "### …")
# stays output, unless that "### …" line is followed by evidence.sh's "- utc: " header (a cut-off block).
# Outside a fence any "### " heading ends the current block.
status=0
CLAIM=$2 awk '
  BEGIN { want = "### " ENVIRON["CLAIM"]; mine = 0; fence = 0; n = 0; found = 0 }
  fence {
    if ($0 ~ /^exit=-?[0-9]+$/ && n > 0 && buf[n - 1] == "```") {
      if (mine) {
        m = n - 1
        for (i = 0; i < m; i++) last[i] = buf[i]
        rc = substr($0, 6)
        found = 1
      }
      fence = 0; mine = 0; n = 0
      next
    }
    # A block cut off before its closing fence must not run on into the next one: a "### " line followed by
    # the "- utc: " header line evidence.sh writes starts a new block and drops the open one.
    if ($0 ~ /^- utc: / && n > 0 && substr(buf[n - 1], 1, 4) == "### ") {
      mine = (buf[n - 1] == want); fence = 0; n = 0
      next
    }
    buf[n++] = $0
    next
  }
  /^### / { mine = ($0 == want); n = 0; next }
  $0 == "```text" { fence = 1; n = 0; next }
  END {
    if (!found) exit 1
    for (i = 0; i < m; i++) print last[i]
    print "EXIT=" rc
  }
' "$file" || status=$?

if [ "$status" -eq 1 ]; then
  echo "evidence-block.sh: no complete block for that claim in $file" >&2
fi
exit "$status"
