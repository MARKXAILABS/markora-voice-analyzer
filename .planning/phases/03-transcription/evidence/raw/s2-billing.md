VERDICT: PENDING: six broken requests were sent, but Deepgram answered 400 when its log was read, so there is no cost for any case yet.

### S-2 usage by case
- utc: 2026-12-31T08:20:19Z
- git: a0150b3-dirty

$ tools/proof/run.sh s2 usage

```text
Picked up JAVA_TOOL_OPTIONS: -Dapple.awt.UIElement=true
Picked up JAVA_TOOL_OPTIONS: -Dapple.awt.UIElement=true
PROOF usage_log: failed
PROOF usage_status: 400
```
exit=1

