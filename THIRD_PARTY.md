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
| Material Symbols Rounded (39 glyphs: outlined, weight 400, 24 px; two `fill1` variants) | https://github.com/google/material-design-icons (`symbols/web/<name>/materialsymbolsrounded/<name>_24px.svg`) | `10ecc14790612ca8fd164e3f4ffe9c16fc50d5b7` | Apache-2.0 | `shared/src/commonMain/kotlin/com/markxailabs/markora/ui/Glyphs.kt` (SVG path strings copied verbatim; no runtime download) |

Notes:
- Concentus is identified as BSD-3-Clause from its clause text. GitHub's licence detector reports
  NOASSERTION because the file opens with a multi-holder preamble and ends with an Opus addendum.
  The Maven artifact `io.github.jaredmdobson:concentus` is not used: its POM's SCM repository returns
  404. Evidence: `.planning/phases/01-proof-gates-and-scaffold/evidence/raw/pkg-concentus.md`;
  re-check with `tools/concentus-provenance.sh` (vendored-identity, LICENSE identity, copyleft-word scan).
- Sonic's sha256 was checked against the pinned upstream file when it was vendored (plan 01-08).
- Material Symbols (plan 02-02): the repository licence is Apache-2.0 (GitHub licence API, read
  2026-12-05). Each `Glyphs.kt` property names its source SVG, so a glyph can be re-checked against the
  pinned commit.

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
  (`https://www.apache.org/licenses/LICENSE-2.0.txt`). Phase 2 moved the Ktor client onto the main
  classpath (next bullet), so Licensee now sees it.
- **Phase 2 dependencies.** Licences read from each artifact's POM on Maven Central or Google Maven
  (2026-12-05). "Apache-2.0" below means the POM says "The Apache Software License, Version 2.0".
  - `:androidApp`: `androidx.media3:media3-exoplayer` and `media3-session` 1.11.1, `androidx.work:work-runtime-ktx`
    2.12.0, `androidx.browser:browser` 1.10.0: Apache-2.0.
  - `:androidApp`: `com.google.android.gms:play-services-auth` 22.0.0: "Android Software Development Kit
    License", `https://developer.android.com/studio/terms.html`. Not an SPDX id, so the `androidApp`
    `licensee {}` block carries one reasoned `allowUrl(...)` for it (added in plan 02-17).
  - `:desktopApp`: `net.java.dev.jna:jna` 5.19.1: dual-licensed, LGPL-2.1-or-later or Apache-2.0 at the
    user's choice (POM lists both). This project takes it under Apache-2.0; Licensee accepts any listed licence.
  - `:shared`: `io.ktor:ktor-client-core`, `ktor-client-content-negotiation`, `ktor-serialization-kotlinx-json`
    and `ktor-client-okhttp` 3.6.2: Apache-2.0. `io.ktor:ktor-client-mock` 3.6.2 (jvmTest only): Apache-2.0.
  - `:shared`: `org.slf4j:slf4j-api` 2.0.20, transitive via the Ktor client: MIT (declared in the parent
    `slf4j-bom` POM with URL `https://opensource.org/license/mit`, which Licensee does not map to SPDX, so
    both apps carry a version-pinned `allowDependency` with a reason, plan 02-01).
  - `:shared`: `org.jetbrains.compose.material3.adaptive:adaptive`, `adaptive-layout`, `adaptive-navigation`
    1.3.0; `org.jetbrains.compose.material3:material3-adaptive-navigation-suite` 1.13.0;
    `org.jetbrains.androidx.navigation:navigation-compose` 2.10.0;
    `org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose` 2.11.0;
    `org.jetbrains.androidx.navigationevent:navigationevent-compose` 1.1.0 (02-08; already transitive via navigation-compose): Apache-2.0.
  - `:shared` (jvmTest only): `androidx.room3:room3-testing` 3.0.3: Apache-2.0.
- **Python tool dependencies** (development only, never shipped): `tools/stt-eval/requirements.txt`
  (hash-pinned). The direct dependencies `jiwer` 4.0.0 (Apache-2.0) and `indic-transliteration`
  2.3.83 (MIT) were vetted in plan 01-03; see
  `.planning/phases/01-proof-gates-and-scaffold/evidence/raw/pkg-python.md`.
