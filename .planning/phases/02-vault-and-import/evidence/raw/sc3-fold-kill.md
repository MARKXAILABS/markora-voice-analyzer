VERDICT: GO — Fold download killed at 56 %, resumed by Range (206), safe 29 to 30

### SC-3 safe before Fold
- utc: 2026-12-23T09:29:52Z
- git: eb19c1c-dirty

$ sqlite3 -separator   /var/folders/w0/58c0yl4n0m1_s59x2xwgm1180000gn/T//fold-db/vault.db SELECT 'SAFE', count(*) FROM recording r JOIN audio_blob b ON b.sha256 = r.audioSha256 WHERE b.localLostAtMs IS NULL AND r.duplicateOfId IS NULL

```text
SAFE 29
```
exit=0

### SC-3 safe after Fold
- utc: 2026-12-23T09:36:03Z
- git: eb19c1c-dirty

$ sqlite3 -separator   /var/folders/w0/58c0yl4n0m1_s59x2xwgm1180000gn/T//fold-db/vault.db SELECT 'SAFE', count(*) FROM recording r JOIN audio_blob b ON b.sha256 = r.audioSha256 WHERE b.localLostAtMs IS NULL AND r.duplicateOfId IS NULL

```text
SAFE 30
```
exit=0

### SC-3 range resume Fold
- utc: 2026-12-23T09:36:03Z
- git: eb19c1c-dirty

$ grep -E ^FACT O-5 range_status ~/Markora-private/phase2/markora-fold-sc3.log

```text
FACT O-5 range_status: 206
```
exit=0

### SC-3 kill point Fold (measured)
- utc: 2026-12-23T09:36:03Z
- git: eb19c1c-dirty

$ sqlite3 -separator   /var/folders/w0/58c0yl4n0m1_s59x2xwgm1180000gn/T//fold-db/vault.db SELECT 'KILL', 'partial_bytes=1771716', 'total_bytes=' || progressTotal, 'pct=' || (1771716*100/progressTotal) FROM job ORDER BY createdAtMs DESC LIMIT 1

```text
KILL partial_bytes=1771716 total_bytes=3158528 pct=56
```
exit=0

