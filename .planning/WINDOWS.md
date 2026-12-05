---
schema_version: 1
open_count: 1
waived_count: 0
fixed_count: 1
total_count: 2
last_updated: 2026-12-05T16:35:22.853Z
---

# Broken Windows Ledger

> Cross-phase defect register. With `workflow.windows_enforce` enabled, `/gsd-ship` blocks while `open_count > 0`.
> Waive with `gsd-tools windows waive <id> "<reason>"` (reason required).
> Mark fixed with `gsd-tools windows fixed <id>`.

| id | phase | kind | file | line | description | status | reason | recorded_at | resolved_at |
|----|-------|------|------|------|-------------|--------|--------|-------------|-------------|
| 1 | 02 | stub | shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/VaultStore.kt |  | VaultStore.commit stores Ogg only (other formats Rejected UNSUPPORTED_FORMAT) until the 02-06 AudioSniffer supplies ext/mime | fixed |  | 2026-12-05T15:02:19.874Z | 2026-12-05T16:35:22.853Z |
| 2 | 02 | unrun-verify | .github/workflows/ci.yml |  | 02-01 done_requires_ci_gate: phase PR full CI lane not yet run on a head containing 02-01 (branch not pushed by the executor) | open |  | 2026-12-05T15:02:19.998Z |  |

````json
[
  {
    "id": 1,
    "kind": "stub",
    "phase": "02",
    "file": "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/VaultStore.kt",
    "line": null,
    "description": "VaultStore.commit stores Ogg only (other formats Rejected UNSUPPORTED_FORMAT) until the 02-06 AudioSniffer supplies ext/mime",
    "status": "fixed",
    "reason": "",
    "recorded_at": "2026-12-05T15:02:19.874Z",
    "resolved_at": "2026-12-05T16:35:22.853Z",
    "milestone": "v1.0"
  },
  {
    "id": 2,
    "kind": "unrun-verify",
    "phase": "02",
    "file": ".github/workflows/ci.yml",
    "line": null,
    "description": "02-01 done_requires_ci_gate: phase PR full CI lane not yet run on a head containing 02-01 (branch not pushed by the executor)",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-05T15:02:19.998Z",
    "resolved_at": null,
    "milestone": "v1.0"
  }
]
````
