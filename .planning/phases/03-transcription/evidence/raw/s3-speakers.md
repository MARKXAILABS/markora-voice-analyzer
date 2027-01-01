VERDICT: NO-GO: criterion 3's speaker clause is not guaranteed: with voice samples 46.70% of the speaking time of the repeated hour had the same speaker as in the first hour, with the overlap alone 0.00%, and at least 95.0% was needed, so voice samples are dropped.

### S-3 same voice after two hours
- utc: 2026-12-31T11:39:48Z
- git: 7cc3ad8-dirty

$ bash -c grep -E "^(PROOF|SPEND) " "$HOME/Markora-private/phase3/s3/run.log"

```text
PROOF restart_option: none
SPEND s3-overlap: expected_usd=0.967200 ledger_usd=2.262568 stop_usd=60
PROOF s3_overlap_parts_done: 4/4
PROOF s3_overlap_slowest_part_s: 96.958
PROOF s3_overlap_speakers: 33
PROOF s3_overlap_longest_gap_s: 14.790
PROOF s3_overlap_times_go_back: no
PROOF s3_overlap_sample_spans: 0
PROOF s3_overlap_compared_s: 3202.505
PROOF s3_overlap_same_voice_pct: 0.00
SPEND s3-samples: expected_usd=1.001156 ledger_usd=3.549725 stop_usd=60
PROOF s3_samples_parts_done: 4/4
PROOF s3_samples_slowest_part_s: 111.329
PROOF s3_samples_speakers: 20
PROOF s3_samples_longest_gap_s: 14.820
PROOF s3_samples_times_go_back: no
PROOF s3_samples_sample_spans: 33
PROOF s3_samples_compared_s: 3191.455
PROOF s3_samples_same_voice_pct: 46.70
PROOF samples: drop
PROOF finished: yes
```
exit=0

