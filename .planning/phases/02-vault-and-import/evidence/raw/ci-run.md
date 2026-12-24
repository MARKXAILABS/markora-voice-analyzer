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

