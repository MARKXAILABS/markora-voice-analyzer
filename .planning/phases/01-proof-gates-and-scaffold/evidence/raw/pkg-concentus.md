# Concentus provenance decision (01-08 Task 1, orchestrator ruling 3, D-25/D-29/D-30)

Rule: use Maven `io.github.jaredmdobson:concentus:1.0.2` only if the publisher's source repository exists, is not archived, and every source file in the 1.0.2 sources jar matches its tag; otherwise vendor `lostromb/concentus` at commit 9edc8dcd3ae9f3fa4793c03ff3caeaec1add42c5 unchanged.

### Maven Central POM of concentus 1.0.2 (jaredmdobson publish): licence name and SCM URL
- utc: 2026-12-01T22:57:25Z
- git: 2c01f4d-dirty

$ tools/concentus-provenance.sh pom

```text
    <licenses>
        <license>
            <name>LICENSE</name>
            <url>https://raw.githubusercontent.com/lostromb/concentus/master/LICENSE</url>
            <distribution>repo</distribution>
        </license>
    </licenses>
    <scm>
        <url>https://github.com/jaredmdobson/concentus.git</url>
    </scm>
```
exit=0

### Publisher source repository jaredmdobson/concentus exists?
- utc: 2026-12-01T22:57:28Z
- git: 2c01f4d-dirty

$ gh api repos/jaredmdobson/concentus --jq "REPO \(.full_name) archived=\(.archived)"

```text
{"message":"Not Found","documentation_url":"https://docs.github.com/rest/repos/repos#get-a-repository","status":"404"}gh: Not Found (HTTP 404)
```
exit=1

### Upstream lostromb/concentus repository state
- utc: 2026-12-01T22:57:28Z
- git: 2c01f4d-dirty

$ gh api repos/lostromb/concentus --jq "REPO \(.full_name) archived=\(.archived) default_branch=\(.default_branch)"

```text
REPO lostromb/concentus archived=false default_branch=master
```
exit=0

### Upstream pinned commit exists
- utc: 2026-12-01T22:57:29Z
- git: 2c01f4d-dirty

$ gh api repos/lostromb/concentus/commits/9edc8dcd3ae9f3fa4793c03ff3caeaec1add42c5 --jq "COMMIT \(.sha) committed=\(.commit.committer.date)"

```text
COMMIT 9edc8dcd3ae9f3fa4793c03ff3caeaec1add42c5 committed=2026-11-17T20:27:03Z
```
exit=0

### Vendored org.concentus byte-identical to upstream at the pinned commit, LICENSE identical, GPL-word scan empty
- utc: 2026-12-01T22:57:32Z
- git: 2c01f4d-dirty

$ tools/concentus-provenance.sh vendored

```text
VENDORED-IDENTICAL upstream_files=124 vendored_files=124
LICENSE-IDENTICAL-TO-UPSTREAM
GPL-WORD-SCAN: no match (PASS)
```
exit=0

### Vendored LICENSE sha256
- utc: 2026-12-01T22:57:32Z
- git: 2c01f4d-dirty

$ shasum -a 256 desktopApp/src/jvmMain/java/org/concentus/LICENSE

```text
4e007268b8ff31011aab16e2bc77303b13e619d3e49b5a1e344ad197525e11b9  desktopApp/src/jvmMain/java/org/concentus/LICENSE
```
exit=0

### Vendored LICENSE text: BSD-3-Clause conditions
- utc: 2026-12-01T22:57:32Z
- git: 2c01f4d-dirty

$ sed -n 6,19p desktopApp/src/jvmMain/java/org/concentus/LICENSE

```text
Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions are met:

* Redistributions of source code must retain the above copyright notice, this
  list of conditions and the following disclaimer.

* Redistributions in binary form must reproduce the above copyright notice,
  this list of conditions and the following disclaimer in the documentation
  and/or other materials provided with the distribution.

* Neither the name of Internet Society, IETF or IETF Trust, nor the
   names of specific contributors, may be used to endorse or promote
   products derived from this software without specific prior written
   permission.
```
exit=0

### Licence detector result for the upstream repo
- utc: 2026-12-01T22:57:42Z
- git: 2c01f4d-dirty

$ gh api repos/lostromb/concentus --jq "LICENSE-DETECTED spdx=\(.license.spdx_id) name=\(.license.name)"

```text
LICENSE-DETECTED spdx=NOASSERTION name=Other
```
exit=0

Decision: the publisher repository returns 404, so the rule fails at its first condition (the sources-jar-vs-tag comparison is moot) and Concentus is vendored unchanged from upstream at the pinned commit into desktopApp/src/jvmMain/java/org/concentus/ (package org.concentus; the Maven package io.github.jaredmdobson.concentus is not used). The licence text is BSD-3-Clause (D-30 allowlist); the repo-level detector reports NOASSERTION (block above) because the file adds a multi-holder preamble and an Opus binaries addendum, so the identification rests on the clause text captured above.

CONCENTUS-DECISION: VENDOR lostromb/concentus@9edc8dcd3ae9f3fa4793c03ff3caeaec1add42c5
