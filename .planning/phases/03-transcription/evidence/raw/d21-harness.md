VERDICT: GO: the seven golden clips through the app have a pooled script-neutral error of 31.22%, 0.10 points from the harness's 31.12%; at most 1.0 point was allowed.

### D-21 golden clips through the app
- utc: 2027-01-01T06:22:00Z
- git: 5a69cb5-dirty

$ bash -c grep -E "^(PROOF|SPEND) " "$HOME/Markora-private/phase3/golden/run.log"; grep -q -x "PROOF finished: yes" "$HOME/Markora-private/phase3/golden/run.log"

```text
PROOF restart_option: none
PROOF clip_1: state=DONE status=200
PROOF clip_2: state=DONE status=200
PROOF clip_3: state=DONE status=200
PROOF clip_4: state=DONE status=200
PROOF clip_5: state=DONE status=200
PROOF clip_6: state=DONE status=200
PROOF clip_7: state=DONE status=200
PROOF requests_sent: 7
PROOF golden_answers: 7
SPEND golden: expected_usd=0.180005 ledger_usd=3.762815 stop_usd=60
PROOF finished: yes
```
exit=0

### D-21 app equals harness
- utc: 2027-01-01T06:27:33Z
- git: 3b4ab8b

$ bash -c set -euo pipefail; D="$HOME/Markora-private/phase3/golden-copy"; cmp "$D/refs.lock" "$HOME/MarkoraGolden/refs.lock"; O=$(uv run --quiet --no-project --python 3.13 --with-requirements tools/stt-eval/requirements.txt python -I tools/stt-eval/eval.py score --golden "$D"); echo "PROOF reference_lock: verified"; grep -E "^\| (POOLED|[A-Z]+-[0-9]+) .*\| C2 \|" <<< "$O"; awk -F "|" "/^\| POOLED decision .*\| C2 \|/{w=\$6+0; n++} END{if (n!=1) exit 1; printf \"PROOF golden_c2_wer_skel_pct: %.2f\nPROOF golden_reference_pct: 31.12\nPROOF golden_difference_pt: %.2f\n\", w, w-31.12}" <<< "$O"

```text
PROOF reference_lock: verified
| EN-1 | en | C2 | 27.55 | 27.55 | 21.87 | 90.14 | 0 | n/a | 100.00 |
| EN-2 | en | C2 | 11.31 | 10.97 | 8.42 | 98.53 | 2 | n/a | 100.00 |
| HE-5 | hinglish | C2 | 39.24 | 38.34 | 24.54 | 100.00 | 0 | 99.58 | 100.00 |
| HI-1 | hinglish | C2 | 22.24 | 19.08 | 10.16 | 89.73 | 0 | 99.04 | 96.70 |
| HI-2 | hi | C2 | 50.81 | 45.31 | 21.12 | 95.06 | 0 | 100.00 | 93.33 |
| HI-3 | hinglish | C2 | 29.13 | 28.40 | 20.42 | 57.07 | 1 | 100.00 | 100.00 |
| HI-4 | hinglish | C2 | 34.40 | 31.86 | 22.16 | 83.68 | 0 | 100.00 | 99.29 |
| POOLED decision | - | C2 | 33.81 | 31.22 | 19.13 | 82.67 | 1 | 99.70 | 98.92 |
| POOLED en | - | C2 | 20.17 | 20.01 | 15.66 | 94.20 | 2 | n/a | 100.00 |
PROOF golden_c2_wer_skel_pct: 31.22
PROOF golden_reference_pct: 31.12
PROOF golden_difference_pt: 0.10
```
exit=0

