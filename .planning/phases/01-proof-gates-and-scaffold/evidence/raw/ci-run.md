### PR CI run
- utc: 2026-12-02T07:41:56Z
- git: 0ee00fd

$ gh run view 46834110169 --repo MARKXAILABS/markora-voice-analyzer --json conclusion,headSha,event,jobs --jq "RUN \(.conclusion) head=\(.headSha) event=\(.event)", (.jobs[] | "JOB \(.conclusion) \(.name)")

```text
RUN success head=0ee00fd172d507de8b5fed33c06c6337434e6b86 event=pull_request
JOB success secrets
JOB success build
```
exit=0

