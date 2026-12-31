VERDICT: PENDING: six broken requests were sent, but Deepgram refuses the first page of its request list (400, INVALID_QUERY_PARAMETER: limit, range), so there is no cost for any case yet.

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

### S-2 usage by case
- utc: 2026-12-31T08:28:35Z
- git: dfc80d6

$ tools/proof/run.sh s2 usage

```text
PROOF usage_log: failed
PROOF usage_status: 400
PROOF usage_call: list
PROOF usage_page: 0
PROOF usage_error: INVALID_QUERY_PARAMETER
```
exit=1

### S-2 usage by case
- utc: 2026-12-31T08:32:39Z
- git: 3a8cf7c

$ tools/proof/run.sh s2 usage

```text
PROOF usage_log: failed
PROOF usage_status: 400
PROOF usage_call: list
PROOF usage_page: 0
PROOF usage_error: INVALID_QUERY_PARAMETER
PROOF usage_param: limit
PROOF usage_reason: range
```
exit=1

