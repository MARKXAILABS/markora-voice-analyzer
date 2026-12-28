---
status: testing
phase: 02-vault-and-import
source: [02-VERIFICATION.md]
started: 2026-12-28T14:22:00Z
updated: 2026-12-28T14:22:00Z
---

## Current Test

number: 1
name: O-1, the "Google Drive inbox folder" wording
expected: |
  Accepted (then an override is recorded in 02-VERIFICATION.md, or SC-2 is reworded in ROADMAP.md), or a change is asked for.
  Import from Drive (Google's picker, both devices) plus the watched Drive-for-desktop folder (Mac) stand in for SC-2's "Google Drive inbox folder".
awaiting: user response

## Tests

### 1. O-1: decide whether Import from Drive (Google's picker, both devices) plus the watched Drive-for-desktop folder (Mac) is accepted as SC-2's "Google Drive inbox folder"
expected: Accepted (then record an override, or reword SC-2 in ROADMAP.md) or a change is asked for. The measured spike ruled out a true inbox folder under drive.file; the wording of the contract is the operator's.
result: [pending]

### 2. Provider keys with real keys on both devices
expected: On the Mac and on the Fold, add a real Deepgram key and a real Anthropic key and tap Test key; it reads Works (or Limited key). Restart the app and tap Test key again; it reads the same, from Keychain / Keystore. Enter a wrong key once; it reads Rejected.
result: [pending]

### 3. Final build on both devices
expected: Rebuild the packaged Mac app and install the final build on the Fold. On each, Sync now, play one Plaud recording to the end, import one file by hand and one from Drive. On the Mac also close the window while audio plays. Same results as the December 23 runs.
result: [pending]

### 4. Fold Drive row, in the same run as test 3
expected: Settings, Google Drive row shows no "couldn't be imported" line. If it shows one, the old short-download defect may have settled that file as refused: import it again through the share sheet, because picking it again in Drive is skipped.
result: [pending]

### 5. Wording of the new Drive row texts
expected: Approved, then added to 02-UI-SPEC.md, or replaced. The texts are "1 file couldn't be imported" / "N files couldn't be imported", "N files waiting to retry", and the two joined with " · ".
result: [pending]

### 6. Publish the Google OAuth app to "In production" (WINDOWS #30, D-19)
expected: The Drive sign-in no longer expires after 7 days.
result: [pending]

### 7. Three plan prohibitions no code check can prove
expected: Confirmed as kept. Play on the detail is the only emphasised control (02-08); no device test or install step uninstalled the app or cleared its data on the phone (02-12); no gate pushed or merged by itself, no force-push, no --no-verify (02-18).
result: [pending]

## Summary

total: 7
passed: 0
issues: 0
pending: 7
skipped: 0
blocked: 0

## Gaps
