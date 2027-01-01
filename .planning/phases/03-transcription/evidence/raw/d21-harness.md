VERDICT: PENDING: the score is not read yet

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

