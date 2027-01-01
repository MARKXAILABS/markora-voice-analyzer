VERDICT: GO: no Plaud MP3 in the Mac's library is over 90 minutes, so by D-03 MP3 is not cut.

The vault database was opened with `mode=ro` and the app was not started. A file is counted when its recording came from Plaud and its audio is an MP3. Its length is the one the vault has. Where the vault has none, `ffprobe -count_packets` counted the frames: 1,152 samples each from 32 kHz up, 576 below.

```sql
SELECT COUNT(*), MAX(COALESCE(b.durationMs, r.durationMs))
FROM recording r JOIN audio_blob b ON b.sha256 = r.audioSha256
WHERE r.sourceKind = 'PLAUD' AND b.ext = 'mp3';
```

### P-4 Plaud MP3 count
- utc: 2027-01-01T04:07:30Z
- git: 5a29c8b-dirty

$ bash build/p4-mp3-count.sh

```text
PROOF mp3_count: 4
PROOF mp3_longest_min: 81.097
PROOF mp3_unknown_length: 0
PROOF split_mp3: no
```
exit=0

### What follows from it

PROOF split_built: no

A Plaud MP3 over 90 minutes would be refused before any spend.

