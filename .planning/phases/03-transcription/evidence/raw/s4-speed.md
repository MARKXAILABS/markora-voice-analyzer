VERDICT: GO: one hour of the default setting took 135.234 s, 254.022 s and 189.740 s, each run under 420 s with status 200 and no lost answer, so the cores stay at 55 minutes.

### S-4 one hour three times
- utc: 2026-12-31T08:20:45Z
- git: a0150b3-dirty

$ bash -c grep -E "^(PROOF|SPEND) " "$HOME/Markora-private/phase3/s4/run.log"

```text
PROOF restart_option: none
SPEND s4a: expected_usd=0.312045 ledger_usd=0.671278 stop_usd=60
PROOF s4a wall_s: 135.234
PROOF s4a status: 200 lost=no
PROOF s4a sent_ms: 3600522
PROOF s4a reported_ms: 3600540
PROOF s4a words: 10492
PROOF s4a speakers: 8
SPEND s4b: expected_usd=0.312045 ledger_usd=0.983323 stop_usd=60
PROOF s4b wall_s: 254.022
PROOF s4b status: 200 lost=no
PROOF s4b sent_ms: 3600522
PROOF s4b reported_ms: 3600540
PROOF s4b words: 10493
PROOF s4b speakers: 8
SPEND s4c: expected_usd=0.312045 ledger_usd=1.295368 stop_usd=60
PROOF s4c wall_s: 189.740
PROOF s4c status: 200 lost=no
PROOF s4c sent_ms: 3600522
PROOF s4c reported_ms: 3600540
PROOF s4c words: 10492
PROOF s4c speakers: 8
PROOF slowest_s: 254.022
PROOF core_ms: 3300000
PROOF finished: yes
```
exit=0

