VERDICT: GO: with thirty hours of transcript the first text stands after 32 ms (target 500), a jump and tap at hour 29 is marked after 24 ms (target 300), and 100 position updates draw no line again (target 0).

### D-15 budgets on the Mac
- utc: 2027-01-01T06:15:59Z
- git: 8b78dbe-dirty

$ bash -c set -u
beside(){ echo "$1: $(uptime | sed 's/.*load/load/')"; echo "  busiest beside it: $(ps -Ao pcpu=,ucomm= -r | awk '$2 !~ /^(ps|awk|bash|uptime|sed)$/' | head -5 | awk '{printf "%s %s%%; ", $2, $1}')"; }
X=shared/build/test-results/jvmTest/TEST-com.markxailabs.markora.ui.TranscriptBudgetTest.xml
beside before
JAVA_TOOL_OPTIONS=-Dapple.awt.UIElement=true scripts/gw :shared:jvmTest --rerun --tests '*TranscriptBudgetTest' >build/scratch/mac.log 2>&1; rc=$?
beside after
grep -oE '(first_text_ms|tap_hour29_ms|find_ms) of each run.*|PROOF .*' "$X"
grep -oE '<testsuite [^>]*(timestamp)="[^"]*"' "$X" | grep -oE 'timestamp="[^"]*"'
exit $rc

```text
before: load averages: 2.52 3.42 3.82
  busiest beside it: claude 5.3%; AppleCentauriAlp 3.7%; Claude 2.8%; PerfPowerService 1.1%; Claude 1.0%; 
after: load averages: 2.55 3.42 3.82
  busiest beside it: java 218.9%; java 54.8%; Claude 18.2%; java 5.7%; Claude 4.7%; 
first_text_ms of each run: 242 39 28 30 32
PROOF first_text_ms: 32 worst=242 target=500 met=yes
tap_hour29_ms of each run: 60 25 24 24 22
PROOF tap_hour29_ms: 24 worst=60 target=300 met=yes
find_ms of each run: 258 235 239 233 236
PROOF find_ms: 236 worst=258
PROOF line_recompositions: 0 target=0 met=yes
timestamp="2027-01-01T06:15:55.525Z"
```
exit=0

