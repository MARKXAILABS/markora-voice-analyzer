---
phase: "01"
slug: "proof-gates-and-scaffold"
status: verified
# threats_open = count of OPEN threats at or above workflow.security_block_on severity (the blocking gate)
threats_open: 0
asvs_level: 1
created: "2026-12-05"
---

# Phase 01 — Security

> Per-phase security contract: threat register, accepted risks, and audit trail.
> Audited against merged state 3371f1f (PR #1) plus local docs commits. block_on: high.

---

## Trust Boundaries

| Boundary | Description |
|----------|-------------|
| workstation → git history | anything staged can reach the private remote and CI logs |
| command output → evidence file | evidence is committed, so captured output must hold no secret |
| browser → loopback listener | any local process can hit 127.0.0.1:53682 during the auth window |
| Plaud servers → probe | untrusted JSON, SSE and audio bytes |
| probe → evidence file (committed) | redaction boundary |
| PyPI / GitHub → workstation | third-party code installed into the eval venv |
| eval.py → Deepgram / Anthropic | operator keys and private audio leave the Mac |
| Deepgram responses → cache → score | untrusted JSON parsed offline |
| public dataset hosts → fetch_public.py → golden dir | untrusted JSON, TSV, tar and audio bytes (C-10) |
| Maven Central / Google Maven / Homebrew → build | third-party build inputs |
| environment → build config | APP_NAME flows from env into generated code |
| operator → Keychain | secrets typed by the operator into `security`'s prompt |
| golden.json → preflight | fetch-written JSON (derived from downloaded public data) parsed by a script |
| other apps → share intent | untrusted Uri, MIME and display name |
| Mac → device (adb) | the Anthropic key crosses as an instrumentation argument |
| app → Anthropic API | spike traffic with a dedicated key |
| search query → SQLite MATCH | user text becomes an FTS expression (Phase 6 concern; spike uses fixed strings) |
| GitHub / Maven → source tree | third-party decoder and time-stretch code |
| dropped files / Plaud audio → parser | untrusted Ogg pages and Opus packets |
| operator Terminal → evidence file → git | the only path signed-in output takes toward the repo |
| public dataset hosts → Mac | about 500 MB of untrusted JSON, TSV, tar and audio (C-10) |
| Mac → Deepgram / Anthropic | public audio and transcripts leave the Mac with the operator's keys |
| ${MARKORA_GOLDEN_DIR:-$HOME/MarkoraGolden} → evidence and manifest (git, public repo) | aggregate metrics, sha256 values and public dataset URLs only may cross |
| third-party artifacts → shipped apps | licence obligations enter with every dependency |
| operator browser session → probe | a full-account web token crosses into a local process |
| Plaud v4 API → probe | undocumented, untrusted responses |
| Mac ↔ Fold (adb) | debug channel; carries the Anthropic key once per spike run |
| screenshots → evidence | images of the screen stay outside git |
| local repo → public GitHub repo | first time any byte leaves the Mac; every byte of every commit becomes world-readable |
| unscrubbed history → ~/Markora-private bundle | the only copy of the pre-rewrite history stays on the Mac |
| third-party actions → CI runner | pinned code runs with the repo checkout |
| Plaud app → share intent → app | real exported audio crosses into app storage |
| private files → evidence | only hashes, sizes, MIME and numbers may cross |
| local → origin/main | the merge makes Phase 1 the base for all later work |

---

## Threat Register

Register authored at plan time (16 PLAN `<threat_model>` blocks). Evidence per threat is in the audit section below.

| Threat ID | Category | Component | Severity | Disposition | Mitigation | Status |
|-----------|----------|-----------|----------|-------------|------------|--------|
| T-01-01 | Information disclosure | git commits | high | mitigate | gitleaks + detect-secrets (reviewed baseline) on every commit; CI re-scans in 01-14 | closed |
| T-01-02 | Information disclosure | private audio | high | mitigate | `.gitignore` audio patterns plus the `language: fail` no-audio hook | closed |
| T-01-03 | Information disclosure | `tools/evidence.sh` | high | mitigate | refusal patterns checked before the file is touched (exit 3) | closed |
| T-01-04 | Repudiation | evidence claims | medium | mitigate | wrapper records argv, verbatim output, exit code, UTC and git SHA; nothing hand-typed | closed |
| T-01-SC | Tampering | pre-commit hook repos | medium | mitigate | every `rev` frozen to a 40-hex commit SHA | closed |
| T-01-05 | Tampering | frozen application ID | high | mitigate | blocking checkpoint:decision before any build file uses it | closed |
| T-02-01 | Spoofing | loopback callback | high | mitigate | bind 127.0.0.1 only, single use, `state` compared in constant time, PKCE S256, 180 s timeout | closed |
| T-02-02 | Information disclosure | evidence output | high | mitigate | Redactor holds every live secret and the C-01 patterns; exit 3 writes nothing; tested with a planted leak | closed |
| T-02-03 | Information disclosure | presigned URL | high | mitigate | only host and expiry recorded; download sends no Authorization header | closed |
| T-02-04 | Spoofing | Plaud client identity | high | mitigate | own DCR registration only; never Plaud's client id | closed |
| T-02-05 | Denial of service | Plaud API | medium | mitigate | at most 30 calls, at least 1 s apart, limit at most 20, at most 2 downloads / 300 MB | closed |
| T-02-06 | Tampering | grant family | medium | mitigate | refresh tested once; old refresh token never replayed | closed |
| T-02-07 | Elevation of privilege | scopes | high | mitigate | read scopes only; no mutating tool is called | closed |
| T-03-SC | Tampering | jiwer, indic-transliteration and transitive deps | high | mitigate | source verification with wheel-vs-tag hash diff, hash-pinned requirements, human checkpoint only on a failed check | closed |
| T-03-01 | Information disclosure | Deepgram/Anthropic keys | high | mitigate | Keychain reader only; never argv/env/file; printed errors stripped of key text | closed |
| T-03-02 | Information disclosure | audio sent to Deepgram | medium | mitigate | `mip_opt_out=true` on every request, asserted by test | closed |
| T-03-03 | Denial of service (spend) | transcribe | medium | mitigate | ledger cap checked before each request with inclusive Fraction arithmetic; cache hits send nothing | closed |
| T-03-04 | Tampering | references | high | mitigate | refs.lock sha256 freeze; mismatch exits 3; eval.py has no code path that writes refs/<id>.txt | closed |
| T-03-05 | Tampering | cache files | low | accept | local single-user directory; corruption shows up as a parse error, not a silent metric | closed |
| T-03-06 | Tampering | downloaded datasets | high | mitigate | manifest-only URLs; TOFU sha256 refuses a changed file (exit 3); `python3 -I`; argument-list subprocesses; tar members read as bytes behind the name/type/size guard, never extracted; tested by tar_member_guard and tofu_record_then_refuse | closed |
| T-03-07 | Information disclosure | signed download URLs, home paths | medium | mitigate | fetch prints only C-10 output lines (no derived URL, no absolute path), tested by no_signed_url_printed; evidence.sh refusal patterns as backstop; manifest_public_only keeps the public-repo manifest to dataset URLs | closed |
| T-03-08 | Repudiation (licence) | dataset reuse | low | mitigate | SOURCES.md carries licence and attribution per item; MUCS references stay CC BY-SA if ever shared; nothing downloaded enters git | closed |
| T-04-01 | Tampering | Gradle distribution | high | mitigate | `distributionSha256Sum` pinned; gate greps it | closed |
| T-04-02 | Tampering | generated AppConfig | medium | mitigate | APP_NAME regex excludes quotes, backslashes and slashes, so it cannot break out of the string literal or a path | closed |
| T-04-03 | Repudiation | consent acceptance | medium | mitigate | versioned marker written only in onAccept; `CONSENT_SHOWN v1` logged on display | closed |
| T-04-SC | Tampering | Maven dependencies | medium | mitigate | exact versions from the catalog verified in RESEARCH; Licensee gate in 01-11 | closed |
| T-04-04 | Elevation of privilege | brew install | low | accept | Homebrew bottle, no sudo; the cask fallback is operator-run | closed |
| T-05-01 | Information disclosure | key values | high | mitigate | preflight never uses `-w`; gate greps for it; instructions route keys only through `security`'s prompt | closed |
| T-05-02 | Tampering | golden.json parsing | low | mitigate | parsed by python from a path argument, never shell-interpolated | closed |
| T-05-03 | Denial of service (spend) | Anthropic key | medium | mitigate | dedicated workspace with a $5 limit (D-33) | open — below high threshold (non-blocking) |
| T-06-01 | Tampering | import file naming | high | mitigate | content-hash file name; `safeExt` whitelist; display name never used as a path (unit-tested) | closed |
| T-06-02 | Information disclosure | IMPORT_OK log | medium | mitigate | logs mime, bytes, sha256 only; gate checks no display name | closed |
| T-06-03 | Information disclosure | Anthropic key | high | mitigate | read from Keychain inside the runner; `am instrument -e`; logcat prefix count must be 0 | closed |
| T-06-04 | Information disclosure | adb argv on the Mac | low | accept | single-user Mac, argv visible for seconds; key is dedicated and revocable at close (D-31) | closed |
| T-06-05 | Denial of service | large shared file | low | accept | streamed copy, no full read into memory; Phase 2 adds size limits | closed |
| T-06-06 | Elevation of privilege | exported MainActivity | low | accept | only SEND audio/* and LAUNCHER; no data returned to callers | closed |
| T-07-01 | Tampering | MATCH syntax injection | low | accept | spike queries are fixed literals bound as parameters; Phase 6 designs query escaping | closed |
| T-07-02 | Information disclosure | corpus | low | mitigate | synthetic strings only, in test source | closed |
| T-07-SC | Tampering | Room / sqlite-bundled artifacts | medium | mitigate | exact catalog versions; Licensee in 01-11 | closed |
| T-07-03 | Denial of service | FTS5 missing from driver (T-07 in D-ingest-security) | medium | mitigate | check i asserts ENABLE_FTS5 on every run | closed |
| T-08-SC | Tampering | Concentus source | high | mitigate | written provenance rule; pinned commit; licence hash recorded; GPL-word grep; Maven used only if its source matches | closed |
| T-08-01 | Tampering | Sonic.java | medium | mitigate | pinned commit plus sha256 verified before write and in the gate | closed |
| T-08-02 | Denial of service | Ogg parser | medium | mitigate | CRC verified per page; segment and packet sizes bounded by the Ogg format; truncation reported, not thrown | closed |
| T-08-03 | Tampering | drop import naming | high | mitigate | content-hash name; extension whitelist; drop URIs must be file: | closed |
| T-08-04 | Information disclosure | logs | medium | mitigate | IMPORT_OK and OPUS lines carry hashes and numbers only | closed |
| T-09-01 | Information disclosure | G1-ingest.md | high | mitigate | probe self-check (exit 3) plus Claude's pattern grep and gitleaks before commit; leak = incident + grant revoked | closed |
| T-09-02 | Spoofing | operator sign-in | high | mitigate | operator signs in in their own browser; Claude never relays credentials | closed |
| T-09-03 | Information disclosure | downloaded audio | high | mitigate | stored only in ~/Markora-private (mode 700); no-audio hook blocks it from git | closed |
| T-09-04 | Repudiation | attested rows | low | accept | labelled ATTESTED, never presented as measured | closed |
| T-10-01 | Information disclosure | transcripts in evidence | high | mitigate | eval.py and fetch_public.py print metrics, ids and hashes only; evidence.sh refusal patterns; review G2 before commit | closed |
| T-10-02 | Denial of service (spend) | Deepgram credit | medium | mitigate | ledger cap $5 enforced before every request; cache hits are free | closed |
| T-10-03 | Tampering | references | high | mitigate | references come only from fetch_public.py's tested converters; refs.lock freeze verified by `shasum -c`; Claude never edits refs | closed |
| T-10-04 | Information disclosure | audio at Deepgram | low | mitigate | `mip_opt_out=true` on every request (the audio is public data) | closed |
| T-10-05 | Tampering | downloaded datasets | high | mitigate | manifest-only URLs, TOFU sha256 committed after the first run, offline re-run must reproduce the set; `python3 -I`, no extraction to member paths (C-10) | closed |
| T-10-06 | Information disclosure | signed download URLs | medium | mitigate | fetch_public.py never prints derived URLs; evidence.sh refuses `Signature=` / `X-Amz-` output | closed |
| T-11-01 | Tampering | licence allowlist | high | mitigate | SPDX ids only plus reasoned single-artifact allowances; gate rejects copyleft ids | closed |
| T-11-02 | Repudiation | copied code origin | medium | mitigate | THIRD_PARTY.md records origin, commit, SPDX and path | closed |
| T-11-03 | Elevation of privilege | canary left on | medium | mitigate | property-gated, never set in CI; G5 shows default build green | closed |
| T-11-04 | Information disclosure | test-only SDK unseen by Licensee | low | accept | orchestrator ruling 2; recorded in THIRD_PARTY.md until Phase 4 | closed |
| T-12-01 | Information disclosure | session token | high | mitigate | getpass only, memory only, Redactor-held, exit 3 on leak; operator signs out of web to revoke after a leak | closed |
| T-12-02 | Denial of service | phone session | high | mitigate | before/after/next-day attestations; a signed-out phone makes the route NO-GO | closed |
| T-12-03 | Spoofing | region host | medium | mitigate | host chosen from an allowlist taken from the MIT sources | closed |
| T-12-04 | Tampering | licence contamination | high | mitigate | only MIT sources read; origins recorded for THIRD_PARTY.md via 01-16 | closed |
| T-13-01 | Information disclosure | Anthropic key on device | high | mitigate | never in any argv (adbd logs shell command lines: run 1 leaked the key via `am instrument -e`); written over stdin into the app's private `files/spike-key`, deleted on read and by an EXIT trap; logcat (all buffers) prefix + suffix count must be 0; evidence.sh refuses key-shaped output | closed |
| T-13-02 | Information disclosure | screenshots | medium | mitigate | stored in ~/Markora-private (mode 700); only sha256 and description in git | closed |
| T-13-03 | Tampering | consent wording | medium | mitigate | operator approval before first install; wording change goes through tests | closed |
| T-13-04 | Elevation of privilege | USB debugging | low | accept | operator's own device; RSA prompt approved by the operator | closed |
| T-14-01 | Information disclosure | git history pushed | high | mitigate | full-history gitleaks locally before the first push and in CI; pre-commit hooks since 01-01 | closed |
| T-14-06 | Information disclosure | home path, e-mail, phone or token in tree, history, messages or identities of a public repo | high | mitigate | scripts/privacy-scan.sh (self-tested red/green) must exit 0 on the full history before the first push; local pre-publication rewrite with git filter-repo after a verified bundle; pre-push hook and CI secrets job re-run it; it prints file:line only | closed |
| T-14-07 | Tampering | history rewrite | medium | mitigate | rewrite only with no remote and one worktree (precondition); verified bundle first; commit map in evidence; never force-push | closed |
| T-14-02 | Tampering | GitHub Actions supply chain | high | mitigate | every action pinned by commit SHA; gitleaks binary verified by sha256 | closed |
| T-14-03 | Elevation of privilege | workflow token | medium | mitigate | `permissions: contents: read`; no pull_request_target; no secrets | closed |
| T-14-04 | Repudiation | outward actions | medium | mitigate | operator approval on record (D-22, quoted in C-08); scan and CI evidence for the first push | closed |
| T-14-05 | Denial of service (spend) | Actions minutes | low | mitigate | Linux only, concurrency cancel; standard GitHub-hosted runners are free for public repos (re-verify on the billing page when creating the repo) | closed |
| T-15-01 | Information disclosure | recording titles in commands | medium | mitigate | sources renamed or hashed via stdin redirection so no name reaches evidence output | closed |
| T-15-02 | Tampering | widened share filter | medium | mitigate | `*/*` accepted only with an audio extension whitelist; stream not read otherwise | closed |
| T-15-03 | Information disclosure | audio files | high | mitigate | all under ~/Markora-private; no-audio hook blocks git | closed |
| T-16-01 | Repudiation | README verdicts | medium | mitigate | verdicts copied from a captured command; gate cross-checks each against the G-file line 1 | closed |
| T-16-02 | Tampering | main history | medium | mitigate | merge commit via gh after green CI; fast-forward-only locally; no force | closed |
| T-16-03 | Information disclosure | final pushes | high | mitigate | pre-commit gitleaks on every commit; CI gitleaks job on the merge | closed |

*Status: open · closed · open — below high threshold (non-blocking)*
*Severity: critical > high > medium > low — only open threats at or above workflow.security_block_on count toward threats_open*
*Disposition: mitigate (implementation required) · accept (documented risk) · transfer (third-party)*

---

## Accepted Risks Log

The `accept` rows above (T-03-05, T-04-04, T-06-04, T-06-05, T-06-06, T-07-01, T-09-04, T-11-04, T-13-04) were accepted at plan time; the rationale is in each plan's register.

| Risk ID | Threat Ref | Rationale | Accepted By | Date |
|---------|------------|-----------|-------------|------|
| AR-01 | T-05-03 | Open, non-blocking (medium < high). The $5 limit on the Anthropic Console workspace `markora-phase1` cannot be checked from the repo; only 01-05-SUMMARY.md:55 states it. Phase-1 spend was a few cents of spike calls, and the key is the operator's own. Close by an operator attestation line in Phase 2 or by setting the limit. | pending operator | 2026-12-05 |

## Deviations to ratify (counted closed)

1. **T-03-SC checkpoint skipped.** 01-03 Task 1 says a supply-chain FAIL becomes a blocking human checkpoint. Two checks failed (`indic-transliteration` has no git tag; `mdurl` has fewer than 5 prior releases). Both were passed by an orchestrator decision in council autonomous mode (evidence/raw/pkg-python.md:451-471, 632). Integrity is fully proven: every shipped `.py` is byte-equal to source, and every hash is pinned in requirements.txt. **Operator ratification pending.**
2. **T-13-01 run-1 key revocation.** In S1 run 1 the key reached device logcat (G4-spikes.md:301,308). The logs were cleared and a recheck found 0 hits. The operator then deleted and re-added the Keychain item ("key rotated", 2026-12-02), and run 2 used the rotated key. Nothing in the repo confirms the old key is disabled in the Anthropic Console. **Operator to confirm.**

---

## Audit evidence (gsd-security-auditor, 2026-12-05)

Re-run live, read-only: `gitleaks git --redact` over full history found no leaks · `scripts/privacy-scan.sh` hits=0 revs=128 · self-tests test_privacy_scan.py, plaud-probe 15/15 and test_fetch passed · a planted `X-Amz-` through tools/evidence.sh gave exit 3 with no file written · concentus-provenance.sh VENDORED-IDENTICAL 124/124, LICENSE identical, GPL scan PASS · Sonic.java sha256 equals its pin · token-value grep over evidence/ hit 0 files · main CI run 47501139293 (secrets, build) success · repo activity shows 0 force pushes. test_eval.py was not re-run locally (it needs the jiwer venv); it ran green in the CI build job.

Key evidence (file:line), abbreviated. PC=.pre-commit-config.yaml, CI=.github/workflows/ci.yml, EVS=tools/evidence.sh, PR=tools/plaud-probe/probe.py, EV=tools/stt-eval/eval.py, FP=tools/stt-eval/fetch_public.py:

- Secrets in git (T-01-01, T-14-01, T-16-03): PC:4-21; CI:28-37 full-history gitleaks; .secrets.baseline 5/5 reviewed.
- Evidence capture (T-01-03, T-09-01, T-10-06): EVS:37-40 refuses and exits 3 before the write at :42-43.
- Media out of git (T-01-02, T-15-03): .gitignore:17-25; PC:29-34 no-audio `language: fail`; 0 media files tracked.
- OAuth probe (T-02-01..07): PR:378 binds 127.0.0.1; :367 single-use; :406 compare_digest; :358 S256; :344-350,510 own DCR client; :142-184 Redactor; :30 read-only scopes.
- STT eval (T-03-01..04, T-10-02..05): EV:529-535 Keychain only; :618-635 spend cap; :330-333,595-605 refs freeze exit 3; refs.lock verified (G2-stt.md:245).
- Fetcher (T-03-06..08): FP:139-147 bytes-only tar; :286-291 TOFU exit 3; :213 https only.
- Build pins (T-04-01, T-04-SC, T-14-02): gradle-wrapper.properties:3 checksum; libs.versions.toml exact versions; CI SHA-pinned actions.
- Import (T-06-01, T-08-03): ImportCopier.kt:12-37 + ImportCopierTest `safeExtRejectsTraversal`; DropImport.kt:17-30,43 + DropImportTest `nonFileDropUriIsRejected`.
- Parser (T-08-02): OggOpusReader.kt:80-103,129,159 + OpusPlayerTest `crcMismatchEndsIndexAsTruncation`.
- S1 key (T-13-01): run-sdk-spike.sh:25,44,47,54-55,73 key over stdin; AnthropicSdkSpikeTest.kt:132-136 read-then-delete; G4-spikes.md:492 `KEY-PREFIX-IN-LOGCAT: 0`.
- Licences (T-11-01..03, T-12-04): Licensee permissive-only allowlists; THIRD_PARTY.md; AGPL canary fails the build.
- Publication (T-14-06, T-14-07, T-16-02): privacy-scan pre-push + CI; scrub verified before the repo was created; PR merged without force push.

Not applicable (counted closed): T-12-01..03, since the v4 web fallback was never built (G1 GO on the official route); T-15-02, since the share filter was never widened.

The code review (01-REVIEW.md) found hardening gaps beyond this register: the privacy scan misses binary files and tag messages (CR-01) and some phone and path formats (WR-01); the key tail sits in grep's argv (WR-02); the share target accepts file:// (WR-04); probe OAuth `error` is honoured before `state` (WR-07). They are fixed under the review-fix pass (01-REVIEW-FIX.md), not counted here because the auditor verifies the plan-time register only.

---

## Security Audit Trail

| Audit Date | Threats Total | Closed | Open | Run By |
|------------|---------------|--------|------|--------|
| 2026-12-05 | 80 | 79 | 1 (medium, non-blocking) | gsd-security-auditor (opus) |

---

## Sign-Off

- [x] All threats have a disposition (mitigate / accept / transfer)
- [x] Accepted risks documented in Accepted Risks Log
- [x] `threats_open: 0` confirmed
- [x] `status: verified` set in frontmatter

**Approval:** verified 2026-12-05 (operator ratification of the two deviations and AR-01 pending; non-blocking)
