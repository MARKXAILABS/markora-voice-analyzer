VERDICT: MEASURED: of the 75 loud places without a word in the 30-hour run, a second model hears speech at 15, none at 43 and is unsure at 17; nobody has listened. Of two long places that were sent again, one came back in the run's own setting.

### D-10 the 75 loud places without a word
- utc: 2027-01-01T08:45:16Z
- git: 66f39e0

$ python3 -I /private/tmp/claude-501/s/299602242788/scratchpad/count.py

```text
rule: speech = at least 3 words with a mean probability of 0.5 or more; no_speech = no word; unsure = the rest
by the rule alone: speech 19 places 158.4 s (longest 16.67), no_speech 43 places 154.1 s (longest 12.32), unsure 13 places 55.1 s (longest 13.64)
after the four too fast ones were moved to unsure: speech 15 places 148.3 s (longest 16.67), no_speech 43 places 154.1 s (longest 12.32), unsure 17 places 65.2 s (longest 13.64)
PROOF loud_gaps: 75
PROOF loud_gaps_s: 367.6
PROOF second_model_speech: 15
PROOF second_model_speech_s: 148.3
PROOF second_model_no_speech: 43
PROOF second_model_no_speech_s: 154.1
PROOF second_model_unsure: 17
PROOF second_model_unsure_s: 65.2
== sent again: words Deepgram gave inside the place
book (14.8 s) short: 3 words, mean confidence 0.64
book (14.8 s) long: 13 words, mean confidence 0.89
book (14.8 s) english: 23 words, mean confidence 0.98
talk A (13.0 s) short: 38 words, mean confidence 0.92
talk B (6.0 s) short: 1 words, mean confidence 0.57
talk B (6.0 s) long: 6 words, mean confidence 0.78
talk B (6.0 s) english: 5 words, mean confidence 0.85
talk C (3.6 s) short: 1 words, mean confidence 1.00
talk C (3.6 s) long: 2 words, mean confidence 0.81
talk C (3.6 s) english: 0 words, mean confidence 0.00
short, long = the run's own language setting, piece of the place with 10 s on each side, piece of about 60 s; english = plain English, short piece
nobody has listened to any of these places
```
exit=0

