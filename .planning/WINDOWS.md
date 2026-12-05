---
schema_version: 1
open_count: 3
waived_count: 0
fixed_count: 2
total_count: 5
last_updated: 2026-12-05T16:52:20.259Z
---

# Broken Windows Ledger

> Cross-phase defect register. With `workflow.windows_enforce` enabled, `/gsd-ship` blocks while `open_count > 0`.
> Waive with `gsd-tools windows waive <id> "<reason>"` (reason required).
> Mark fixed with `gsd-tools windows fixed <id>`.

| id | phase | kind | file | line | description | status | reason | recorded_at | resolved_at |
|----|-------|------|------|------|-------------|--------|--------|-------------|-------------|
| 1 | 02 | stub | shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/vault/VaultStore.kt |  | VaultStore.commit stores Ogg only (other formats Rejected UNSUPPORTED_FORMAT) until the 02-06 AudioSniffer supplies ext/mime | fixed |  | 2026-12-05T15:02:19.874Z | 2026-12-05T16:35:22.853Z |
| 2 | 02 | unrun-verify | .github/workflows/ci.yml |  | 02-01 done_requires_ci_gate: phase PR full CI lane not yet run on a head containing 02-01 (branch not pushed by the executor) | fixed |  | 2026-12-05T15:02:19.998Z | 2026-12-05T16:52:20.259Z |
| 3 | 02 | deviation | shared/src/commonMain/kotlin/com/markxailabs/markora/ui/settings/SettingsScreen.kt |  | 02-07: three copy strings not in the UI-SPEC contract need operator approval: malformed-key inline error, Show key / Hide key reveal toggle | open |  | 2026-12-05T16:49:57.581Z |  |
| 4 | 02 | deviation | shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/settings/KeyTestClient.kt |  | 02-07: KeyTestResult folds 429 and 5xx into UNREACHABLE (per plan), so the distinct UI-SPEC lines 'Test: 429' / 'Test: 5xx' cannot be chosen; 02-08 must carry the status or accept one line | open |  | 2026-12-05T16:49:57.695Z |  |
| 5 | 02 | deviation | shared/src/commonMain/kotlin/com/markxailabs/markora/ui/settings/SettingsScreen.kt |  | 02-07: confirm dialogs do not move initial focus to the safe button (UI-SPEC 'default focus first') | open |  | 2026-12-05T16:49:57.810Z |  |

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
    "status": "fixed",
    "reason": "",
    "recorded_at": "2026-12-05T15:02:19.998Z",
    "resolved_at": "2026-12-05T16:52:20.259Z",
    "milestone": "v1.0"
  },
  {
    "id": 3,
    "kind": "deviation",
    "phase": "02",
    "file": "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/settings/SettingsScreen.kt",
    "line": null,
    "description": "02-07: three copy strings not in the UI-SPEC contract need operator approval: malformed-key inline error, Show key / Hide key reveal toggle",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-05T16:49:57.581Z",
    "resolved_at": null,
    "milestone": "v1.0"
  },
  {
    "id": 4,
    "kind": "deviation",
    "phase": "02",
    "file": "shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/settings/KeyTestClient.kt",
    "line": null,
    "description": "02-07: KeyTestResult folds 429 and 5xx into UNREACHABLE (per plan), so the distinct UI-SPEC lines 'Test: 429' / 'Test: 5xx' cannot be chosen; 02-08 must carry the status or accept one line",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-05T16:49:57.695Z",
    "resolved_at": null,
    "milestone": "v1.0"
  },
  {
    "id": 5,
    "kind": "deviation",
    "phase": "02",
    "file": "shared/src/commonMain/kotlin/com/markxailabs/markora/ui/settings/SettingsScreen.kt",
    "line": null,
    "description": "02-07: confirm dialogs do not move initial focus to the safe button (UI-SPEC 'default focus first')",
    "status": "open",
    "reason": "",
    "recorded_at": "2026-12-05T16:49:57.810Z",
    "resolved_at": null,
    "milestone": "v1.0"
  }
]
````
