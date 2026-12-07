VERDICT: PENDING — Mac leg captured; O-2 verdict in 02-16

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

