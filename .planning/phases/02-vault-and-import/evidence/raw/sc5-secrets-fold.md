VERDICT: PENDING — Fold leg captured; O-2 verdict in 02-16

### SC-5 secret shapes Fold
- utc: 2026-12-07T19:01:21Z
- git: 923dfb9

$ tools/secret-shape-count.sh log=/var/folders/w0/58c0yl4n0m1_s59x2xwgm1180000gn/T//markora-fold.log app=/var/folders/w0/58c0yl4n0m1_s59x2xwgm1180000gn/T//markora-fold-data

```text
SECRETS log files=1 hits=0
SECRETS app files=15 hits=0
```
exit=0

### SC-5 keystore file Fold
- utc: 2026-12-07T19:01:21Z
- git: 923dfb9-dirty

$ adb shell run-as com.markxailabs.markora ls no_backup

```text
androidx.work.workdb
androidx.work.workdb-shm
androidx.work.workdb-wal
secretstore.v1
```
exit=0

