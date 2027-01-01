VERDICT: PENDING: the run has not been read yet

### D-10 30 hours started
- utc: 2027-01-01T06:22:58Z
- git: 2a1bb17-dirty

$ bash -c set -e; P="$HOME/Markora-private/phase3"; grep -E "^PROOF (shape_ms|shape_bytes|speech_s): " "$P/material/build30h.log"; grep -q -x "MATERIAL build30h finished: exit=0" "$P/material/build30h.log"; echo "PROOF quiet_lines_planted: $(grep -c "^LAYOUT quiet_line " "$P/material/thirty-hours.layout")"; L="$P/long30/run.log"; for k in restart_option material_ms parts_planned expected_usd; do grep -m 1 "^PROOF $k: " "$L"; done; echo "PROOF long30_started: yes"

```text
PROOF shape_ms: 108000003
PROOF shape_bytes: 460800609
PROOF speech_s: 104847 in 2251 stretches
PROOF quiet_lines_planted: 6
PROOF restart_option: once
PROOF material_ms: 108000003
PROOF parts_planned: 33
PROOF expected_usd: 9.692800
PROOF long30_started: yes
```
exit=0

