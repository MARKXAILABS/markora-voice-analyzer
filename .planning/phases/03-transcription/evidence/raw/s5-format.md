VERDICT: GO: Deepgram answered 200 over HTTP/2 to the rebuilt public file and to one real recording, and the lengths differ by 19 ms and 0 ms (limit 100 ms).

### S-5 rebuilt file accepted
- utc: 2026-12-31T08:02:05Z
- git: 55f667e

$ bash tools/proof/run.sh s5-rebuilt transcribe ~/Markora-private/phase3/material/s5-public.ogg

```text
Picked up JAVA_TOOL_OPTIONS: -Dapple.awt.UIElement=true
Picked up JAVA_TOOL_OPTIONS: -Dapple.awt.UIElement=true
SLF4J(W): No SLF4J providers were found.
SLF4J(W): Defaulting to no-operation (NOP) logger implementation
SLF4J(W): See https://www.slf4j.org/codes.html#noProviders for further details.
stt.sweep broken=0 lost=0 jobs=0
stt.client result=Answer status=200 bytes=355180 error=null
stt.part part=1 result=Answer seconds=300 bytes=1224113 wallMs=4642
stt.lines lines=48 words=961 speakers=2
PROOF state: DONE
PROOF parts_done: 1/1
PROOF status: 200
PROOF http_version: HTTP/2.0
PROOF sent_ms: 300201
PROOF reported_ms: 300220
PROOF length_difference_ms: 19
PROOF words: 961
PROOF speakers: 2
PROOF wall_s: 4.724
PROOF error: none
SPEND s5-rebuilt: expected_usd=0.026017 ledger_usd=0.026017 stop_usd=60
```
exit=0

### S-5 one real recording end to end
- utc: 2026-12-31T08:02:10Z
- git: 55f667e-dirty

$ bash tools/proof/run.sh s5-real real-short

```text
Picked up JAVA_TOOL_OPTIONS: -Dapple.awt.UIElement=true
Picked up JAVA_TOOL_OPTIONS: -Dapple.awt.UIElement=true
PROOF real_short: none
```
exit=1

### S-5 one real recording end to end
- utc: 2026-12-31T08:06:51Z
- git: ca1d80c

$ bash tools/proof/run.sh s5-real real-short

```text
Picked up JAVA_TOOL_OPTIONS: -Dapple.awt.UIElement=true
Picked up JAVA_TOOL_OPTIONS: -Dapple.awt.UIElement=true
PROOF real_short_ms: 244800
SLF4J(W): No SLF4J providers were found.
SLF4J(W): Defaulting to no-operation (NOP) logger implementation
SLF4J(W): See https://www.slf4j.org/codes.html#noProviders for further details.
stt.sweep broken=0 lost=0 jobs=0
stt.client result=Answer status=200 bytes=287325 error=null
stt.part part=1 result=Answer seconds=244 bytes=998150 wallMs=4908
stt.lines lines=82 words=745 speakers=3
PROOF state: DONE
PROOF parts_done: 1/1
PROOF status: 200
PROOF http_version: HTTP/2.0
PROOF sent_ms: 244800
PROOF reported_ms: 244800
PROOF length_difference_ms: 0
PROOF words: 745
PROOF speakers: 3
PROOF wall_s: 4.981
PROOF error: none
SPEND s5-real: expected_usd=0.021216 ledger_usd=0.047233 stop_usd=60
```
exit=0

