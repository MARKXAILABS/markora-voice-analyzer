VERDICT: GO: joined again with step 3 of C-09, the three stored runs keep every word, its order and its voice, and get back 20 words that only one of two parts heard, all of them in `long30`.

This file does not judge `long30`: the gap at seam 31 is one of its 75 gaps over 2 s, and the three checks that failed there stay failed without it.
`doubled` is not independent of the rule, which holds a word back by its letters too: that it is 0 shows that the code does what the rule says. `same_sound` is for the reader and no check: added words with an unpaired shown word within 1 s, whatever its letters.

### C-09 step 3 on every stored run
- utc: 2027-01-01T11:18:40Z
- git: 7ad591e

$ bash -c for r in long30 s3-overlap s3-samples; do uv run --no-project --python 3.13 --with-requirements tools/stt-eval/requirements.txt python -I tools/proof/rejoin.py "$HOME/Markora-private/phase3/$r-seam/vault.db" "$r" || exit; done

```text
PROOF long30_seams: 32
PROOF long30_seams_cut_elsewhere: 0
PROOF long30_words_before: 292236
PROOF long30_words_after: 292256
PROOF long30_lost: 0
PROOF long30_added: 20
PROOF long30_doubled: 0
PROOF long30_same_sound: 3
PROOF long30_order_kept: yes
PROOF long30_voices_one_to_one: yes
PROOF long30_seam_4: from_later=0 from_earlier=1
PROOF long30_seam_14: from_later=1 from_earlier=0
PROOF long30_seam_31: from_later=18 from_earlier=0
PROOF s3-overlap_seams: 3
PROOF s3-overlap_seams_cut_elsewhere: 0
PROOF s3-overlap_words_before: 26825
PROOF s3-overlap_words_after: 26825
PROOF s3-overlap_lost: 0
PROOF s3-overlap_added: 0
PROOF s3-overlap_doubled: 0
PROOF s3-overlap_same_sound: 0
PROOF s3-overlap_order_kept: yes
PROOF s3-overlap_voices_one_to_one: yes
PROOF s3-samples_seams: 3
PROOF s3-samples_seams_cut_elsewhere: 0
PROOF s3-samples_words_before: 26816
PROOF s3-samples_words_after: 26816
PROOF s3-samples_lost: 0
PROOF s3-samples_added: 0
PROOF s3-samples_doubled: 0
PROOF s3-samples_same_sound: 0
PROOF s3-samples_order_kept: yes
PROOF s3-samples_voices_one_to_one: yes
```
exit=0

