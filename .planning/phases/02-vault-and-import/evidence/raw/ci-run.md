### CI run phase PR
- utc: 2026-12-24T09:47:50Z
- git: 7bfc89e

$ gh run view 51557771746 --json conclusion,headSha,event,jobs --jq "RUN \(.conclusion) head=\(.headSha) event=\(.event)", (.jobs[] | "JOB \(.conclusion) \(.name)")

```text
RUN success head=7bfc89e17a535edc9b0abb44df54066d06c75561 event=pull_request
JOB success desktop-macos
JOB success build
JOB success secrets
```
exit=0

### CI run phase PR
- utc: 2026-12-28T13:09:42Z
- git: 928eee8

$ gh run view 52300541157 --json conclusion,headSha,event,jobs --jq "RUN \(.conclusion) head=\(.headSha) event=\(.event)", (.jobs[] | "JOB \(.conclusion) \(.name)")

```text
RUN success head=928eee84a9aedc19396fc913c92c5b1b2face5ed event=pull_request
JOB success desktop-macos
JOB success secrets
JOB success build
```
exit=0

### CI run main push
- utc: 2026-12-28T13:26:51Z
- git: 928eee8-dirty

$ gh run view 52302102525 --json conclusion,headSha,event,jobs --jq "RUN \(.conclusion) head=\(.headSha) event=\(.event)", (.jobs[] | "JOB \(.conclusion) \(.name)")

```text
error connecting to api.github.com
check your internet connection or https://githubstatus.com
```
exit=1

### CI run main push
- utc: 2026-12-28T13:39:59Z
- git: 928eee8-dirty

$ gh run view 52302102525 --json conclusion,headSha,event,jobs --jq "RUN \(.conclusion) head=\(.headSha) event=\(.event)", (.jobs[] | "JOB \(.conclusion) \(.name)")

```text
RUN failure head=9aeb8157525743a9f2ffc3ef686a67c6d9db19c6 event=push
JOB success secrets
JOB success desktop-macos
JOB failure build
```
exit=0

### CI run main push
- utc: 2026-12-28T13:45:44Z
- git: 928eee8-dirty

$ gh run view 52302102525 --json conclusion,headSha,event,jobs --jq "RUN \(.conclusion) head=\(.headSha) event=\(.event)", (.jobs[] | "JOB \(.conclusion) \(.name)")

```text
RUN success head=9aeb8157525743a9f2ffc3ef686a67c6d9db19c6 event=push
JOB success build
JOB success desktop-macos
JOB success secrets
```
exit=0

