VERDICT: GO — no secret shapes in Fold logs or app data; secret store is in no_backup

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

### SC-5 secret shapes Fold
- utc: 2026-12-23T08:10:20Z
- git: 9fdc2c1-dirty

$ tools/secret-shape-count.sh log=/var/folders/w0/58c0yl4n0m1_s59x2xwgm1180000gn/T//markora-fold.log app=/var/folders/w0/58c0yl4n0m1_s59x2xwgm1180000gn/T//markora-fold-data

```text
SECRETS log files=1 hits=0
SECRETS app files=0 hits=0
```
exit=0

### SC-5 keystore file Fold
- utc: 2026-12-23T08:10:20Z
- git: 9fdc2c1-dirty

$ adb shell run-as com.markxailabs.markora ls no_backup

```text
adb: no devices/emulators found
```
exit=1

### SC-5 secret shapes Fold
- utc: 2026-12-23T08:16:21Z
- git: 9fdc2c1-dirty

$ tools/secret-shape-count.sh log=/var/folders/w0/58c0yl4n0m1_s59x2xwgm1180000gn/T//markora-fold.log app=/var/folders/w0/58c0yl4n0m1_s59x2xwgm1180000gn/T//markora-fold-data

```text
SECRETS log files=1 hits=0
SECRETS app files=17 hits=0
```
exit=0

### SC-5 keystore file Fold
- utc: 2026-12-23T08:16:22Z
- git: 9fdc2c1-dirty

$ adb shell run-as com.markxailabs.markora ls no_backup

```text
androidx.work.workdb
androidx.work.workdb-shm
androidx.work.workdb-wal
secretstore.v1
```
exit=0

### SC-5 secret shapes Fold
- utc: 2026-12-24T06:59:40Z
- git: 481b45e-dirty

$ tools/secret-shape-count.sh log=/var/folders/w0/58c0yl4n0m1_s59x2xwgm1180000gn/T/mk-fold-logs app=/var/folders/w0/58c0yl4n0m1_s59x2xwgm1180000gn/T/mk-fold-data

```text
SECRETS log files=3 hits=0
SECRETS app files=17 hits=0
```
exit=0

### SC-5 keystore file Fold
- utc: 2026-12-24T06:59:42Z
- git: 481b45e-dirty

$ adb shell run-as com.markxailabs.markora ls no_backup

```text
androidx.work.workdb
androidx.work.workdb-shm
androidx.work.workdb-wal
secretstore.v1
```
exit=0

### SC-5 secret shapes Fold
- utc: 2026-12-24T07:32:41Z
- git: fa6d6ac-dirty

$ tools/secret-shape-count.sh log=/var/folders/w0/58c0yl4n0m1_s59x2xwgm1180000gn/T/mk-fold-logs app=/var/folders/w0/58c0yl4n0m1_s59x2xwgm1180000gn/T/mk-fold-data

```text
SECRETS log files=3 hits=0
SECRETS app files=17 hits=0
```
exit=0

