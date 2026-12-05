# Third-party code and licences

This file records where reused code comes from and under which licence (LEGAL-01, decision D-29).
The build enforces the licence rules (D-30): `./gradlew check` runs Licensee on both apps
(default-deny, SPDX allowlist Apache-2.0, MIT, BSD-2-Clause, BSD-3-Clause, ISC) and
`scripts/licence-header-scan.sh`, which fails on any AGPL, GPL or LGPL header in code or config.

## 1. Ported or copied code

Licensee only sees Maven dependencies, so vendored source is recorded here by hand.

| Component | Origin | Commit | SPDX | Files in this repo |
|---|---|---|---|---|
| Concentus (pure-Java Opus decoder, a port of libopus) | https://github.com/lostromb/concentus (Java tree) | `9edc8dcd3ae9f3fa4793c03ff3caeaec1add42c5` | BSD-3-Clause | `desktopApp/src/jvmMain/java/org/concentus/` (124 `.java` files, vendored unchanged, plus upstream `LICENSE`) |
| Sonic (pitch-preserving speed change) | https://github.com/waywardgeek/sonic | `1d7051354f32392a3b3cdb8a8bcfe56e6f8b744f` | Apache-2.0 (file header: "licensed under the Apache 2.0 license") | `desktopApp/src/jvmMain/java/sonic/Sonic.java` |

Notes:
- Concentus is identified as BSD-3-Clause from its clause text. GitHub's licence detector reports
  NOASSERTION because the file opens with a multi-holder preamble and ends with an Opus addendum.
  The Maven artifact `io.github.jaredmdobson:concentus` is not used: its POM's SCM repository returns
  404. Evidence: `.planning/phases/01-proof-gates-and-scaffold/evidence/raw/pkg-concentus.md`;
  re-check with `tools/concentus-provenance.sh` (vendored-identity, LICENSE identity, copyleft-word scan).
- Sonic's sha256 was checked against the pinned upstream file when it was vendored (plan 01-08).

## 2. Consulted, not copied

These projects were read for protocol and API behaviour. No code, text or assets from them are in
this repository, and none may be copied in.

| Project | Origin | Licence | Why it cannot be copied |
|---|---|---|---|
| Riffado | https://github.com/riffado/riffado | AGPL-3.0 | Copyleft; incompatible with the app's licence policy |
| `@plaud-ai/cli` | npm package | No licence declared | All rights reserved by default |
| `@plaud-ai/mcp` | npm package | No licence declared | All rights reserved by default |
| plaud-toolkit | https://github.com/sergivalverde/plaud-toolkit | No licence file in the repository | All rights reserved by default |

No MIT-licensed source was ported in Phase 1. The official Plaud route worked (G1), so plan 01-12
did not build the v4 fallback and ported nothing from OpenPlod or plaude-archiver (01-12 SUMMARY,
section "MIT sources ported": "None."). A later port from either repo adds its row to section 1 here.

## 3. Dependencies

- **Licensee reports.** `./gradlew :androidApp:licensee :desktopApp:licensee` (also part of `check`)
  writes one `artifacts.json` per variant:
  `androidApp/build/reports/licensee/androidDebug/`, `androidApp/build/reports/licensee/androidRelease/`
  and `desktopApp/build/reports/licensee/jvm/`. Plan 01-14 adds CI, which uploads them as a build artifact.
  The apps cover everything `:shared` ships; Licensee is not applied to `:shared` itself
  (Licensee issue 591 with the KMP library plugin).
- **Test-only SDKs (Phase 1).** `com.anthropic:anthropic-java` 3.16.0 and Ktor
  (`io.ktor:ktor-client-okhttp` 3.6.2) are `androidTestImplementation` only, so Licensee does not see
  them until Phase 4 adds them to the app. Licences from their Maven Central POMs (read 2026-12-02):
  `anthropic-java`, `anthropic-java-core`, `anthropic-java-client-okhttp` 3.16.0: `Apache-2.0`;
  `ktor-client-okhttp` and `ktor-client-okhttp-jvm` 3.6.2: "The Apache Software License, Version 2.0"
  (`https://www.apache.org/licenses/LICENSE-2.0.txt`).
- **Python tool dependencies** (development only, never shipped): `tools/stt-eval/requirements.txt`
  (hash-pinned). The direct dependencies `jiwer` 4.0.0 (Apache-2.0) and `indic-transliteration`
  2.3.83 (MIT) were vetted in plan 01-03; see
  `.planning/phases/01-proof-gates-and-scaffold/evidence/raw/pkg-python.md`.
