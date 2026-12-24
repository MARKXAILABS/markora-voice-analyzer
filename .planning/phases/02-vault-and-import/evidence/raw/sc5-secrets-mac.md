VERDICT: GO — no secret shapes in Mac logs or app data; grant is in the Keychain

### SC-5 secret shapes Mac
- utc: 2026-12-06T19:15:58Z
- git: 3731cc3-dirty

$ tools/secret-shape-count.sh log=~/Markora-private/phase2/markora-mac-run.log app=~/Library/Application Support/com.markxailabs.markora

```text
SECRETS log files=1 hits=0
SECRETS app files=9 hits=0
```
exit=0

### SC-5 keychain item Mac
- utc: 2026-12-06T19:15:58Z
- git: 3731cc3-dirty

$ bash -c security find-generic-password -s com.markxailabs.markora -a PLAUD_GRANT >/dev/null 2>&1

```text
```
exit=0

### SC-5 secret shapes Mac
- utc: 2026-12-24T06:59:39Z
- git: 481b45e-dirty

$ tools/secret-shape-count.sh log=/var/folders/w0/58c0yl4n0m1_s59x2xwgm1180000gn/T/mk-mac-logs app=~/Library/Application Support/com.markxailabs.markora

```text
SECRETS log files=2 hits=0
SECRETS app files=9 hits=0
```
exit=0

### SC-5 keychain item Mac
- utc: 2026-12-24T06:59:40Z
- git: 481b45e-dirty

$ bash -c security find-generic-password -s com.markxailabs.markora -a PLAUD_GRANT >/dev/null 2>&1

```text
```
exit=0

### SC-5 secret shapes Mac
- utc: 2026-12-24T07:32:37Z
- git: fa6d6ac

$ tools/secret-shape-count.sh log=/var/folders/w0/58c0yl4n0m1_s59x2xwgm1180000gn/T/mk-mac-logs app=~/Library/Application Support/com.markxailabs.markora

```text
SECRETS log files=2 hits=0
SECRETS app files=9 hits=0
```
exit=0

