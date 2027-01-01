VERDICT: GO: the end of a new run on 30 corrected hours fits into a heap of 64 MB, with 192 MB allowed. Without corrections it fits into 32 MB, the smallest heap that was tried.

Measured on the Mac with made-up words, in a process of its own for each step (32, 64, 96, 128, 160, 192, 256 MB). Two runs over the same 33 answers of an hour are put together, and between them one replacement in 5,353 lines and 300 single corrections are stored. Every one of them is in the lines of the second run.

Two assumptions, until somebody reads the Fold's own numbers:

- The phone gives the app 256 MB of heap, the usual size on large phones for an app that does not ask for more, and 64 MB of that are enough for the screen and everything else. That leaves 192 MB.
- The phone's runtime needs about as much room for the same objects as the desktop's. It counts them a little differently.

What the numbers leave out: memory outside the heap, such as SQLite's own pages, and the time it takes on the phone.

A lack of memory does not always end the same way. In 32 MB the run below ended with an OutOfMemoryError. Two runs before it ended the whole process inside the SQLite library, which fills an array without looking whether it got one; the machine's report counted the missing memory. The answers are stored before that, so nothing would be paid again either way.

### D-12 memory of a new run with corrections at 30 hours
- utc: 2027-01-01T11:50:10Z
- git: 822c366-dirty

$ bash -c scripts/gw :shared:jvmTest --rerun --tests "*RerunMemoryTest" > /dev/null 2>&1 || echo "the run is red"; grep -oE "(PROOF rerun_|corrected=).*" shared/build/test-results/jvmTest/TEST-com.markxailabs.markora.transcribe.RerunMemoryTest.xml

```text
corrected=true: 32 MB are too few, at the end of first, OutOfMemoryError
PROOF rerun_words: 320739
PROOF rerun_lines: 16059
PROOF rerun_edits: 5653
PROOF rerun_fits_mb: 64
PROOF rerun_without_edits_fits_mb: 32
PROOF rerun_limit_mb: 192
```
exit=0

