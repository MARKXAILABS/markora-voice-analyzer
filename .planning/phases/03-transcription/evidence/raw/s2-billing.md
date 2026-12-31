VERDICT: GO: Deepgram's log was read and holds all six broken requests (cut 422, dropped 200, stalled 408), but it shows this key no amount for any of its 459 requests where the documentation puts it, so both billing words are unknown for that reason and the log does not answer what a broken request costs; nothing here says that one is free.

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

### S-2 usage by case
- utc: 2026-12-31T08:41:25Z
- git: cc85cf7-dirty

$ tools/proof/run.sh s2 usage

```text
PROOF usage_log: read
PROOF log_entries: 457
PROOF s2_cut_1: status=422 usd=absent
PROOF s2_dropped_1: status=200 usd=absent
PROOF s2_stalled_1: status=408 usd=absent
PROOF s2_cut_2: status=422 usd=absent
PROOF s2_dropped_2: status=200 usd=absent
PROOF s2_stalled_2: status=408 usd=absent
PROOF cut_upload_billed: unknown
PROOF dropped_after_body_billed: unknown
SPEND s2: expected_usd=0.312000 ledger_usd=1.295368 stop_usd=60
```
exit=0

### S-2 usage by case
- utc: 2026-12-31T08:45:48Z
- git: a745849-dirty

$ tools/proof/run.sh s2 usage

```text
PROOF usage_log: read
PROOF log_entries: 458
PROOF s2_cut_1: status=422 usd=absent
PROOF s2_dropped_1: status=200 usd=absent
PROOF s2_stalled_1: status=408 usd=absent
PROOF s2_cut_2: status=422 usd=absent
PROOF s2_dropped_2: status=200 usd=absent
PROOF s2_stalled_2: status=408 usd=absent
PROOF cut_upload_billed: unknown
PROOF dropped_after_body_billed: unknown
SPEND s2: expected_usd=0.312000 ledger_usd=1.295368 stop_usd=60
```
exit=0

### S-2 usage by case
- utc: 2026-12-31T08:49:11Z
- git: c23d83b

$ tools/proof/run.sh s2 usage

```text
PROOF usage_log: read
PROOF log_entries: 459
PROOF log_amounts: 0
PROOF log_detail_fields: none
PROOF s2_cut_1: status=422 usd=absent
PROOF s2_dropped_1: status=200 usd=absent
PROOF s2_stalled_1: status=408 usd=absent
PROOF s2_cut_2: status=422 usd=absent
PROOF s2_dropped_2: status=200 usd=absent
PROOF s2_stalled_2: status=408 usd=absent
PROOF cut_upload_billed: unknown
PROOF dropped_after_body_billed: unknown
SPEND s2: expected_usd=0.312000 ledger_usd=1.295368 stop_usd=60
```
exit=0

