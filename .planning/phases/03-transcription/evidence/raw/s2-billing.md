VERDICT: GO: the six requests are in Deepgram's log, and both billing words are unknown: the log's entries carry no amount field for this key (names read from the entry, its response and its details, of a request answered 200), so the log cannot say what a broken request costs.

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

### S-2 usage by case
- utc: 2026-12-31T08:59:42Z
- git: 096f88a-dirty

$ tools/proof/run.sh s2 usage

```text
PROOF usage_log: read
PROOF log_entries: 461
PROOF log_amounts: 0
PROOF log_entry_fields: api_key_id,callback,created,other,path,project_uuid,response
PROOF log_response_fields: code,completed,deployment,details,token_details
PROOF log_detail_fields: channels,config,duration,features,metadata,method,models,streams,tags,tier,total_audio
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

