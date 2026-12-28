VERDICT: GO — four formats and a Drive file imported and played on Mac and Fold

### SC-2 import counts Mac
- utc: 2026-12-23T08:53:19Z
- git: ab30197

$ sqlite3 -separator   /var/folders/w0/58c0yl4n0m1_s59x2xwgm1180000gn/T//mac-db/vault.db SELECT 'COUNT', r.sourceKind, b.ext, count(*) FROM recording r JOIN audio_blob b ON b.sha256 = r.audioSha256 WHERE r.duplicateOfId IS NULL GROUP BY r.sourceKind, b.ext ORDER BY 2, 3

```text
COUNT DRIVE mp3 1
COUNT IMPORT m4a 1
COUNT IMPORT mp3 3
COUNT IMPORT ogg 2
COUNT IMPORT wav 1
COUNT PLAUD mp3 3
COUNT PLAUD ogg 17
```
exit=0

### SC-2 import counts Fold
- utc: 2026-12-23T08:53:19Z
- git: ab30197-dirty

$ sqlite3 -separator   /var/folders/w0/58c0yl4n0m1_s59x2xwgm1180000gn/T//fold-db/vault.db SELECT 'COUNT', r.sourceKind, b.ext, count(*) FROM recording r JOIN audio_blob b ON b.sha256 = r.audioSha256 WHERE r.duplicateOfId IS NULL GROUP BY r.sourceKind, b.ext ORDER BY 2, 3

```text
COUNT DRIVE mp3 1
COUNT IMPORT m4a 1
COUNT IMPORT mp3 4
COUNT IMPORT ogg 2
COUNT IMPORT wav 1
COUNT PLAUD mp3 3
COUNT PLAUD ogg 17
```
exit=0

### SC-2 play facts Mac
- utc: 2026-12-23T08:53:20Z
- git: ab30197-dirty

$ grep -E ^FACT PLAY started:  ~/Markora-private/phase2/markora-mac-sc2.log

```text
FACT PLAY started: source=IMPORT ext=ogg
FACT PLAY started: source=IMPORT ext=wav
FACT PLAY started: source=IMPORT ext=ogg
FACT PLAY started: source=IMPORT ext=mp3
FACT PLAY started: source=IMPORT ext=mp3
FACT PLAY started: source=DRIVE ext=mp3
FACT PLAY started: source=IMPORT ext=m4a
```
exit=0

### SC-2 play facts Fold
- utc: 2026-12-23T08:53:20Z
- git: ab30197-dirty

$ grep -E ^FACT PLAY started:  ~/Markora-private/phase2/markora-fold-sc2.log

```text
FACT PLAY started: source=IMPORT ext=ogg
FACT PLAY started: source=IMPORT ext=ogg
FACT PLAY started: source=IMPORT ext=wav
FACT PLAY started: source=IMPORT ext=mp3
FACT PLAY started: source=IMPORT ext=m4a
FACT PLAY started: source=DRIVE ext=mp3
```
exit=0

### SC-2 import batches Mac (measured)
- utc: 2026-12-23T09:10:58Z
- git: 49ac66f

$ grep -E ^import\.batch ~/Markora-private/phase2/markora-mac-sc2.log

```text
import.batch files=1 refused=0
import.batch files=1 refused=0
import.batch files=4 refused=0
```
exit=0

### SC-2 import batches Fold (measured)
- utc: 2026-12-23T09:10:58Z
- git: 49ac66f-dirty

$ grep -E ^import\.batch|^drive\.auth pick|^settings\.drive import ~/Markora-private/phase2/markora-fold-sc2.log

```text
import.batch files=1 refused=0
import.batch files=4 refused=0
drive.auth pick=5
settings.drive import=OK imported=5 rejected=0 attention=0
drive.auth pick=1
settings.drive import=OK imported=1 rejected=0 attention=0
```
exit=0

