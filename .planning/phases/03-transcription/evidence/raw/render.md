VERDICT: GO: all thirteen measurements hold on the Mac. Still open for the Fold (03-24): the Hindi letters on Android (M-07 covers the Mac's letters only), the phone's keyboard (M-10) and the times of D-15 (M-11).

Each line is printed by the test that took the number, from rendered pixels and nodes, without a window. Where text is measured, it is measured in the Mac's letters and in wider ones.

Three defects were found on the way, seen red and fixed in the source:

- A row with "Download audio again" in wide letters at text size 1.3 broke its time into pieces and hid its length (M-05).
- A fold while a line was being edited moved the list and ended the following (M-10).
- The phone's keyboard, or one more row of text, under an edited line ended the following (M-10). `TranscriptEditUiTest` holds it with a keyboard that is only a height; the real one is for the Fold.

What the lines leave out:

- M-06: Compose lets every control reach 48 dp, so the size counted is the room a control holds in the layout. The seek bar is drawn 44 dp high; taps above and below it prove the 48.
- M-12: the sort direction in the filters (Phase 2) and the switch in the settings are tinted to show a chosen value. They are no acts and are not counted. The consent page before the app (Phase 1) has the one filled button of its own.
- M-13: one sentence of Phase 2 about the audio file, "kept exactly as it arrived", is not about a transcript and is left out by name.

### UI measurements M-01 to M-13
- utc: 2027-01-01T07:04:05Z
- git: 18cbb5d

$ bash -c JAVA_TOOL_OPTIONS=-Dapple.awt.UIElement=true scripts/gw :shared:jvmTest --rerun --tests "*RenderedContrastTest" --tests "*TargetCensusTest" --tests "*EmphasisCensusTest" --tests "*CopyRulesTest" --tests "*SpendOnceUiTest" --tests "*RenderBackstopTest" --tests "*StateChannelCensusTest" > build/render.log 2>&1 || { echo "the tests failed"; exit 1; }; grep -ho "PROOF M-.*" shared/build/test-results/jvmTest/*.xml | sort > build/render.txt; cat build/render.txt; echo "lines: $(grep -c . build/render.txt)"; test "$(cut -d: -f1 build/render.txt | sort -u | grep -c .)" -eq 13 && test "$(grep -c . build/render.txt)" -eq 13

```text
PROOF M-01: states: 17 words, 17 paths; overlap: at most 0.45 in 91 pairs; without colour: 34 badges in both themes, glyph at least 5.6:1, word at least 8.1:1 pass=yes
PROOF M-02: text: 538 texts, lowest 6.07:1 of 4.5; marks: 128 marks, lowest 3.71:1 of 3 pass=yes
PROOF M-03: 36 comparisons with the rail, the find marks and Skip silence on and off, most that anything moved: 0.0 px pass=yes
PROOF M-04: open recording 2 dp, line being played 4 dp, with focus 4 dp and a ring of [2, 2, 2] dp at the other sides, both themes pass=yes
PROOF M-05: 504 renders of every surface at 280 to 720 dp and text sizes 1.0, 1.3 and for the text 2.0, in both letters: 5940 texts whole, 0 cut, 0 out of their frame, 0 on another one pass=yes
PROOF M-06: 4411 sightings of a target at 3 scroll positions and more, smallest side 48.0 dp, 0 overlaps; not counted: 65 times one of the 2 floating controls over an item of the list, 605 times a target inside its line; 23 dp between lines and 4 dp inside at the closest pass=yes
PROOF M-07: the Mac's letters only, Android is not measured: 433786 letter pixels, 0 different from the unclipped text, 0 touched by 32404 pixels of underline pass=yes
PROOF M-08: two taps in one frame, how often each act was done: 'Transcribe recording' 1, 'Transcribe 21 recordings' 1, 'Retry transcription' 1, 'Try again anyway' 1; the last two also as requests at Deepgram pass=yes
PROOF M-09: 4 badge places, 1 rail call site, 11 banners with a border of at least 6.58:1, 3 chip sites and 0 bare chips, 3 cards, 2 snackbar hosts; a rename changed 4 of 4 visible labels and moved the text by 0.0 px pass=yes
PROOF M-10: on the Mac 4 foldings between 360 and 752 dp with a draft and the find bar open and 3 away from the line played or after it: text, match and following kept, the list moved by 0 px, 0 calls to the player; the phone's keyboard is for the Fold pass=fold
PROOF M-11: of 31000 lines 129 were looked at on opening and 111 on a jump to the last; no time was taken here, the times of D-15 are for TranscriptBudgetTest and the Fold pass=fold
PROOF M-12: 136 states, 840 sightings of a control, filled or tonal: Play 38 times, never two at once, any other 0 times; 1 tonal button in the code of the phase pass=yes
PROOF M-13: 1789 texts in the code and 409 sentences put together from them, 4 rules, 0 hits; the scan against deletion ended with 0 pass=yes
lines: 13
```
exit=0

