VERDICT: GO — planted delete turned CI red at noDeleteScan

### SC-3 red proof run
- utc: 2026-12-24T09:55:18Z
- git: 7bfc89e-dirty

$ gh run view 51559233121 --json conclusion,headSha,event,jobs --jq "RUN \(.conclusion) head=\(.headSha) event=\(.event)", (.jobs[] | "JOB \(.conclusion) \(.name)")

```text
RUN failure head=05616533b43055aa5758fcb44f642d41a9bf8d15 event=pull_request
JOB success secrets
JOB success desktop-macos
JOB failure build
```
exit=0

### SC-3 red proof failed task
- utc: 2026-12-24T09:55:21Z
- git: 7bfc89e-dirty

$ bash -c gh run view 51559233121 --log-failed | grep -o 'Task :[A-Za-z0-9:_-]* FAILED' | sort -u

```text
Task :noDeleteScan FAILED
```
exit=0

