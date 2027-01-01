#!/usr/bin/env bash
# The session on the operator's Mac and Fold (plan 03-24), one step per call: tools/proof/session.sh --print | <step>
# Every step says what it does, does it, and keeps what it saw with tools/evidence.sh. `--print` shows all steps and runs none.
#
# Both devices hold real recordings. A step believes no exit code: `am instrument` ends with 0 when a test failed, and a copy can be
# whole for SQLite and still be an old or half one. So files are compared by their SHA-256, before and after, and a new version goes
# on a device only while the copy of this session is whole and still the same as the device. No step takes anything off a device.
# A public repository reads the output: counts and verdicts only. Everything else goes to session.log in the private folder.
# bash 3.2 (macOS). Self-check: tools/proof/test_session.py.
set -uo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/../.." || exit 1
PATH="$PATH:/usr/sbin" # lsof on a Mac
PKG=com.markxailabs.markora
NAME=${APP_NAME:-$(sed -n 's/^APP_NAME=//p' gradle.properties | head -1)}
DATA="$HOME/Library/Application Support/$PKG" VAULT="$HOME/Library/Application Support/$PKG/vault.db"
PRIVATE="$HOME/$NAME-private/phase3"
S="$PRIVATE/session" LOG="$PRIVATE/session/session.log"
RAW=.planning/phases/03-transcription/evidence/raw
SUITES="player.SkipSilenceTest player.PlaybackServiceTest perf.TranscriptPerfTest work.WakeScheduleTest"
CASES=androidApp/src/androidTest/kotlin/com/markxailabs/markora
NUMBERS="first_text_ms tap_hour29_ms find_ms line_recompositions late_frames_pct load_30h_file_ms reader_memory_mb"
UTC='^[0-9]{4}-[0-9]{2}-[0-9]{2}T[0-9]{2}:[0-9]{2}:[0-9]{2}(\.[0-9]+)?Z$'

# One line per step: `<step>: <command>`. The OPERATOR lines above a step are done before it; the step shows them again.
# adb is platform-tools/adb under the sdk.dir of local.properties, always with the one phone that is connected.
IFS= read -r -d '' PLAN <<'EOF'
OPERATOR Mac: Quit the app from its tray icon and leave it closed.
backup-mac: sqlite3 -readonly <library> ".backup <private folder>"; the copy has the same content, is whole, has version 1 and Safe recordings
mac-build: scripts/gw :desktopApp:createDistributable, only while the library is still the same as the copy
OPERATOR Mac: Open the new app. Is the library as before, with every recording Safe?
OPERATOR Mac: Settings: does Plaud still say Connected? If not, stop here and connect it first, or the questions of this session have nothing to ask about.
OPERATOR Mac: Type the Deepgram key, press Test key, wait for Works. The Anthropic key too, if it is at hand.
OPERATOR Mac: Switch on "Transcribe new recordings on this device" and answer "Not now".
OPERATOR Mac: Take two recordings: one in Hinglish, one with two or more speakers. Transcribe the first as Mixed, and press Cmd+Q while it is transcribing. Leave it closed.
quit-facts: sqlite3 -readonly <library>: runs without an end, and how many of their parts are done
OPERATOR Mac: Open the app; the first goes on by itself. Transcribe the second as Mixed. Then "Transcribe again" as Hindi for both.
OPERATOR Mac: Show Mixed for the first and Hindi for the second. Correct five minutes of each by ear: Edit, Find and replace, Undo once, name one speaker. Note each start minute and its language.
OPERATOR Mac: Type a word into a line outside those minutes and press Cmd+Q with the line open. Open the app: is the word there? Undo it.
score: uv run --no-project --python 3.13 --with-requirements tools/stt-eval/requirements.txt python -I tools/proof/score_windows.py <library> <minute of the one that shows Mixed> <minute of the one that shows Hindi>
OPERATOR Mac: "Transcribe again" the shorter one as English: are the names and corrections still there? Then choose its first setting again and press "Use kept transcript".
OPERATOR Mac: Play it at 1.5x with Skip silence and click some words: is the sound where you click?
OPERATOR Mac: Type into a line and leave by the Dock, the tray, the close button and a logout, once each: the words are still there. Escape twice: the line closes without them, nothing else does.
mac-facts: sqlite3 -readonly <library>: recordings against the copy, runs, parts, submissions, corrections and names kept, as counts
OPERATOR Fold: Connect only the Fold to the Mac and unlock it. Do not open the app until the last Fold step.
backup-fold: adb shell am force-stop com.markxailabs.markora; adb exec-out run-as com.markxailabs.markora cat files/vault.db, -wal and -shm; the same SHA-256 on both sides, before and after; the same facts as backup-mac
fold-install: scripts/gw :androidApp:assembleDebug :androidApp:assembleDebugAndroidTest; adb install -r -t for both, only while the phone's library is still the same as the copy
fold-perf-file: scripts/gw :shared:jvmTest --tests '*TranscriptBudgetTest*' --rerun; adb shell run-as com.markxailabs.markora sh -c 'cat > cache/...' for both files; the real-shaped file is timed first, if it is there
OPERATOR Fold: Keep the Fold awake and unlocked, and do not touch it for ten minutes.
fold-suites: adb shell am instrument -w -r -e class com.markxailabs.markora.<suite> com.markxailabs.markora.test/androidx.test.runner.AndroidJUnitRunner, for player.SkipSilenceTest, player.PlaybackServiceTest, perf.TranscriptPerfTest and work.WakeScheduleTest
OPERATOR Fold: Open the app. Is the library as before? Settings: does Plaud still say Connected? If not, stop here, as on the Mac. Type the Deepgram key, leave the switch off.
OPERATOR Fold: The recordings of the Mac say "Not transcribed here". Transcribe one short recording, tap words, scroll, play with Skip silence.
OPERATOR Fold: Transcribe one longer than an hour and press Home as soon as it says "Transcribing". After a minute open the app, press Home again, wait ten minutes, open it: is the transcript there?
OPERATOR Fold: Swipe the app away, open it and transcribe another short one: does it say "Transcribing" within seconds, not after half a minute?
OPERATOR Fold: Are the marks of Hindi letters whole, also on a line with a find mark? With TalkBack on: does Find say how many it found?
OPERATOR Fold: Play, tap Edit on a low line, add a row of words: is the line above the keyboard? Save: the list goes on with the voice and shows no "Back to current line".
OPERATOR Fold: The same again, but scroll with a finger while the line is open. After Save the list stays and shows "Back to current line".
OPERATOR Fold: Fold and unfold while reading, and with a line open. If the open line closes, say so: that is a fault.
OPERATOR Fold: Type into a line and leave by Home, by the app switch and by swiping the app away, once each: the words are still there.
OPERATOR Fold: With a keyboard at hand: Ctrl+F, Ctrl+Z, and a Hindi input method that takes its word with Return. Return must not save the line too early.
OPERATOR Fold: Unfolded, with the list beside it: is the transcript wide enough to read, or too narrow?
fold-facts: adb shell am force-stop com.markxailabs.markora; adb exec-out run-as com.markxailabs.markora cat files/... and cache/perf-result.txt: recordings against the copy, runs, and the seven numbers of the last fold-suites
EOF

usage() { echo "usage: tools/proof/session.sh --print | <step> | score <minute of the one that shows Mixed> <minute of the one that shows Hindi>" >&2; exit 2; }
stop() { echo "STOP: $*" >&2; exit 1; }

# ---- SQLite, read only. A library whose app has closed it well has no side file, and SQLite then refuses to open it read-only, because it
# may not make one. Such a file is read as it stands (immutable): that leaves nothing beside it, and all there is to read is in it.
sq() { sqlite3 -batch -bail -noheader -init /dev/null "$@" 2>>"$LOG"; }
ask() { if [ -e "$1-wal" ]; then sq -readonly "$1" "$2"; else sq -readonly "file:$1?immutable=1" "$2"; fi; }
hash() { shasum -a 256 | cut -d' ' -f1; }

# The facts a copy of the old version has to show.
proof() {
  local integrity version recordings safe
  integrity=$(ask "$1" 'PRAGMA integrity_check')
  [ "$integrity" = ok ] || integrity=damaged
  version=$(ask "$1" 'PRAGMA user_version')
  recordings=$(ask "$1" 'SELECT count(*) FROM recording')
  safe=$(ask "$1" 'SELECT count(*) FROM recording r JOIN audio_blob b ON b.sha256 = r.audioSha256 WHERE b.localLostAtMs IS NULL')
  printf 'PROOF backup_%s\n' "integrity: $integrity" "version: ${version:-unreadable}" "recordings: ${recordings:-unreadable}" "safe: ${safe:-unreadable}"
  [ "$integrity" = ok ] && [ "$version" = 1 ] && [ "${safe:-0}" -ge 1 ]
}

# ---- The copy that counts. `<device>.ok` names its folder, its phone and its files with their hashes. It is written when everything
# has passed and goes away when the next copy begins. The folders themselves stay, all of them.
new_folder() {
  dir="$S/$1/$(date -u +%Y%m%dT%H%M%SZ)-$$"
  mkdir -p "$S/$1" && mkdir "$dir" || stop "no new folder for the copy"
}
keep() { # <device> <phone or -> <file...>
  local device=$1 phone=$2
  shift 2
  { basename "$dir" && echo "$phone" && (cd "$dir" && shasum -a 256 "$@"); } >"$S/$device.new" && mv "$S/$device.new" "$S/$device.ok" || stop "the copy could not be noted"
}
good() { # sets dir
  [ -s "$S/$1.ok" ] || return 1
  dir="$S/$1/$(sed -n 1p "$S/$1.ok")"
  tail -n +3 "$S/$1.ok" | (cd "$dir" && shasum -a 256 -c -s -) 2>>"$LOG"
}
need_copy() { good "$1" || stop "there is no whole copy of this device: run backup-$1 first"; }

clean_tree() {
  [ -z "$(git status --porcelain -- . ':!.planning' 2>&1)" ] || stop "something is not committed: the version that goes on a device must be a commit"
}
# Hidden, so it takes no window from the operator. What Gradle says stays private.
gradle() { JAVA_TOOL_OPTIONS=-Dapple.awt.UIElement=true scripts/gw "$@" </dev/null >>"$LOG" 2>&1 || stop "$step: Gradle failed; the end of session.log in the private folder says why"; }

# ---- The Mac
mac_closed() {
  [ -z "$(pgrep -x "$NAME"; lsof -t -- "$VAULT" "$VAULT-wal" "$DATA/instance.lock" 2>/dev/null)" ] || stop "the app is still running on this Mac: quit it from its tray icon"
}
mac_version() { ask "$VAULT" 'PRAGMA user_version'; }
# The library as the old app left it, or opened by the new one. In between is a change that the copy does not have.
mac_unchanged() {
  local now
  mac_closed
  [ "$(mac_version)" = 2 ] && return
  now=$(ask "$VAULT" .sha3sum)
  [ -n "$now" ] && [ "$now" = "$(ask "$dir/vault.db" .sha3sum)" ] || stop "the library has changed since the copy: run backup-mac again"
}

before_backup_mac() {
  mac_closed
  if good mac && [ "$(mac_version)" != 1 ]; then stop "the library is not the old one any more, or cannot be read; the copy that is there already is whole and stays"; fi
}
do_backup_mac() {
  local now same=no whole=no
  rm -f "$S/mac.ok"
  new_folder mac
  (cd "$dir" && ask "$VAULT" ".backup 'vault.db'") || stop "SQLite could not copy the library"
  now=$(ask "$VAULT" .sha3sum)
  [ -n "$now" ] && [ "$now" = "$(ask "$dir/vault.db" .sha3sum)" ] && same=yes
  echo "PROOF backup_same_content: $same"
  proof "$dir/vault.db" && whole=yes
  mac_closed
  [ "$same$whole" = yesyes ] || stop "this copy does not count; nothing new may go on this Mac"
  keep mac - vault.db
}

before_mac_build() { need_copy mac; mac_unchanged; clean_tree; }
do_mac_build() {
  need_copy mac
  echo "PROOF built_from: $(git rev-parse --short HEAD)"
  gradle :desktopApp:createDistributable
  [ -d "desktopApp/build/compose/binaries/main/app/$NAME.app" ] || stop "there is no app in desktopApp/build/compose/binaries/main/app"
  mac_unchanged
  echo "PROOF mac_build: ok"
}

before_quit_facts() {
  need_copy mac
  mac_closed
  [ "$(mac_version)" = 2 ] || stop "quit-facts comes after the new app has run"
}
do_quit_facts() {
  # A quit leaves the job RUNNING (JobRunner). A run that only waits in the line was not cut by it.
  local facts
  facts=$(ask "$VAULT" "
    CREATE TEMP VIEW cut AS SELECT t.id, j.progressTotal AS total FROM transcript t JOIN job j ON j.kind = 'TRANSCRIBE' AND j.dedupeKey = t.id AND j.state = 'RUNNING' WHERE t.completedAtMs IS NULL;
    SELECT 'PROOF unfinished_at_quit: ' || count(*) FROM cut;
    SELECT 'PROOF parts_done_at_quit: ' ||
      (SELECT count(*) FROM transcript_chunk c JOIN cut ON cut.id = c.transcriptId WHERE EXISTS (SELECT 1 FROM provider_request p WHERE p.payloadKey = c.payloadKey AND p.state = 'DONE'))
      || '/' || (SELECT coalesce(sum(max(coalesce(total, 0), (SELECT count(*) FROM transcript_chunk c WHERE c.transcriptId = cut.id))), 0) FROM cut);") || stop "the library could not be read"
  echo "$facts"
  grep -q '^PROOF unfinished_at_quit: [1-9]' <<<"$facts" || stop "the quit came too late, no run was open: do the same with the second recording"
  grep -q '/[1-9]' <<<"$facts" || stop "the quit came too early, before the recording was cut into parts: open the app, and quit again when it says Transcribing"
}

before_score() {
  [ "$#" -eq 2 ] && [[ "$1 $2" =~ ^[0-9]{1,4}\ [0-9]{1,4}$ ]] || stop "score needs two start minutes: first that of the recording that shows Mixed, then that of the one that shows Hindi"
  need_copy mac
  # Apple's sqlite3 cannot open a library whose app has closed it well; others can, the scorer's too, and leave two side files beside it.
  # So the state is asked, not the error: no side file, and a head that says the library works with one (2 in its 19th byte).
  [ -e "$VAULT-wal" ] || [ "$(head -c 19 "$VAULT" | tail -c 1 | od -An -tu1 | tr -d ' \n')" != 2 ] || stop "open the app and leave it open: reading a library that is closed leaves files beside it"
}
do_score() { uv run --no-project --python 3.13 --with-requirements tools/stt-eval/requirements.txt python -I tools/proof/score_windows.py "$VAULT" "$1" "$2"; }

# ---- The facts of the new library against the copy of the old one: counts, never text.
# An edit is kept when the newest run that was asked for after it shows its words near its time; a name, when a line of that run has it.
# The search can miss an edit that is there (a word joined over two lines, a later edit over a part of it): what is missing is looked at.
facts() { # <library> <copy>
  FACTS=$(ask "$1" "
    ATTACH 'file:$2?immutable=1' AS old;
    CREATE TEMP VIEW safe AS SELECT r.id FROM main.recording r JOIN main.audio_blob b ON b.sha256 = r.audioSha256 WHERE b.localLostAtMs IS NULL;
    CREATE TEMP VIEW was AS SELECT r.id FROM old.recording r JOIN old.audio_blob b ON b.sha256 = r.audioSha256 WHERE b.localLostAtMs IS NULL;
    CREATE TEMP VIEW first AS SELECT recordingId, min(CAST(substr(hlc, 1, 15) AS INTEGER)) AS at FROM main.transcript_edit GROUP BY recordingId;
    CREATE TEMP VIEW after AS SELECT t.id, t.recordingId, t.createdAtMs FROM main.transcript t JOIN first f ON f.recordingId = t.recordingId WHERE t.completedAtMs IS NOT NULL AND t.createdAtMs > f.at;
    CREATE TEMP VIEW newest AS SELECT id, recordingId, max(createdAtMs) AS at FROM after GROUP BY recordingId;
    CREATE TEMP VIEW edit AS SELECT (SELECT instr(group_concat(text, ' '), e.afterText) FROM (SELECT s.text FROM main.transcript_segment s
      WHERE s.transcriptId = n.id AND s.endMs >= e.startMs - 5000 AND s.startMs <= e.endMs + 5000 ORDER BY s.idx)) > 0 AS kept
      FROM main.transcript_edit e JOIN newest n ON n.recordingId = e.recordingId WHERE e.revokedHlc IS NULL AND e.afterText <> '' AND CAST(substr(e.hlc, 1, 15) AS INTEGER) < n.at;
    CREATE TEMP VIEW named AS SELECT EXISTS (SELECT 1 FROM main.transcript_segment s WHERE s.transcriptId = n.id AND s.speakerId = p.id) AS kept
      FROM main.speaker p JOIN newest n ON n.recordingId = p.recordingId WHERE p.name IS NOT NULL AND CAST(substr(p.nameHlc, 1, 15) AS INTEGER) < n.at;
    SELECT 'PROOF safe_before: ' || count(*) FROM was;
    SELECT 'PROOF safe_after: ' || count(*) FROM safe;
    SELECT 'PROOF safe_lost: ' || count(*) FROM was WHERE id NOT IN (SELECT id FROM safe);
    SELECT 'PROOF recordings_lost: ' || count(*) FROM old.recording WHERE id NOT IN (SELECT id FROM main.recording);
    SELECT 'PROOF runs_done: ' || count(*) FROM main.transcript WHERE completedAtMs IS NOT NULL;
    SELECT 'PROOF runs_unfinished: ' || count(*) FROM main.transcript WHERE completedAtMs IS NULL;
    SELECT 'PROOF runs_after_first_edit: ' || count(*) FROM after;
    SELECT 'PROOF parts: ' || count(*) FROM main.transcript_chunk;
    SELECT 'PROOF submissions: ' || count(*) || ' done=' || total(state = 'DONE') || ' failed=' || total(state = 'FAILED') || ' lost=' || total(state = 'LOST') || ' open=' || total(state IN ('UPLOADING', 'SENT')) FROM main.provider_request;
    SELECT 'PROOF parts_sent_twice_after_done: ' || count(*) FROM main.provider_request p WHERE EXISTS
      (SELECT 1 FROM main.provider_request d WHERE d.payloadKey = p.payloadKey AND d.state = 'DONE' AND d.endedAtMs < p.startedAtMs);
    SELECT 'PROOF edits_kept: ' || total(kept) || ' of=' || count(*) FROM edit;
    SELECT 'PROOF names_kept: ' || total(kept) || ' of=' || count(*) FROM named;") || stop "the library could not be read"
  FACTS=$(sed 's/\([0-9]\)\.0/\1/g' <<<"$FACTS") # total() gives 6.0
  echo "$FACTS"
}
need() { # <fact> <-ge or -eq> <number> <what to do>
  local n
  n=$(sed -n "s/^PROOF $1: \([0-9][0-9]*\).*/\1/p" <<<"$FACTS")
  [ -n "$n" ] && [ "$n" "$2" "$3" ] || { echo "NOT YET: $1: $4"; open=1; }
}
lost() { echo $(($(sed -n "s/^PROOF $1: \([0-9]*\) of=\([0-9]*\)$/\2 - \1/p" <<<"$FACTS"))); } # <fact>: "1 of=40" is 39
need_recordings() {
  need safe_before -ge 1 "the copy has no Safe recording"
  need safe_lost -eq 0 "a recording that was Safe is not any more: stop, and change nothing on this device"
  need recordings_lost -eq 0 "a recording is gone from the library: stop, and change nothing on this device"
  need parts_sent_twice_after_done -eq 0 "a part was sent again after it was paid"
}

before_mac_facts() { need_copy mac; [ "$(mac_version)" = 2 ] || stop "mac-facts comes after the new app has run"; }
do_mac_facts() {
  local open=0
  need_copy mac
  facts "$VAULT" "$dir/vault.db"
  need_recordings
  need runs_done -ge 2 "two finished runs are needed"
  need runs_unfinished -eq 0 "a run has not finished"
  need runs_after_first_edit -ge 1 "no run was asked for after the first correction"
  need edits_kept -ge 1 "the newest run shows no correction"
  need names_kept -ge 1 "the newest run shows no name"
  if [ "$open" -eq 0 ]; then
    [ "$(lost names_kept)" -eq 0 ] || echo "LOOK AT: $(lost names_kept) names: the newest run did not find their voices again"
    # Never the bare line: this output is kept in the file where the gate looks for it, and would attest for the operator.
    [ "$(lost edits_kept)" -eq 0 ] || printf '%s\n' "LOOK AT: $(lost edits_kept) edits" \
      "if each is right on the screen, add this line to the file: MAC edits_not_found: $(lost edits_kept) looked at, each is right on the screen (ATTESTED)"
  fi
  return "$open"
}

# ---- The Fold
phone() { # one real phone, and only that one. Sets ADB and serial; the serial is never printed.
  local sdk list
  sdk=$(sed -n 's/^sdk\.dir=//p' local.properties 2>/dev/null | head -1)
  [ -n "$sdk" ] || stop "local.properties has no sdk.dir"
  ADB="$sdk/platform-tools/adb"
  [ -x "$ADB" ] || stop "there is no platform-tools/adb under the sdk.dir of local.properties"
  list=$("$ADB" devices </dev/null 2>>"$LOG" | awk 'on && NF && !/^\*/; /^List of devices/ { on = 1 }')
  [ -n "$list" ] || stop "there is no phone: connect the Fold and unlock it"
  [ "$(wc -l <<<"$list")" -eq 1 ] || stop "more than one phone is connected (or one twice, by cable and by Wi-Fi): connect only the Fold"
  serial=${list%%[[:space:]]*}
  [[ "$serial" != emulator-* ]] || stop "this is an emulator, not the Fold"
  [[ "$list" =~ [[:space:]]device$ ]] || stop "the phone does not let this Mac in: unlock it and allow USB debugging"
  [[ "$(shell 'getprop ro.kernel.qemu; getprop ro.boot.qemu')" != *1* ]] || stop "this is an emulator, not the Fold"
}
shell() { "$ADB" -s "$serial" shell "$1" </dev/null 2>>"$LOG" | tr -d '\r'; }
as_app() { shell "run-as $PKG sh -c '$1'"; }
from_phone() { "$ADB" -s "$serial" exec-out "run-as $PKG cat $1" </dev/null 2>>"$LOG"; }
fold_ready() { # the phone of the copy, and the copy
  phone
  need_copy fold
  [ "$(sed -n 2p "$S/fold.ok")" = "$(printf %s "$serial" | hash)" ] || stop "this is another phone than the one of the last backup-fold"
}
fold_installed() { [ -e "$S/fold.installed" ] || stop "the new version is not on the phone: run fold-install first"; }

fold_closed() { [ "$(shell "pidof $PKG || echo none")" = none ] || stop "the app is running on the phone: Android has started it again. Run the step again"; }
close_fold() { shell "am force-stop $PKG" || stop "the app on the phone could not be stopped"; fold_closed; }
# Every file of the library with its hash, and a last line that says the list is whole.
phone_files() { as_app 'cd files && for f in vault.db vault.db-journal vault.db-shm vault.db-wal; do if [ -e $f ]; then sha256sum $f || exit 1; fi; done && echo end'; }

pull() { # <name of the fact>: the library into the new folder $dir, untouched, and $dir/one.db made from it
  local there f match=yes magic
  close_fold
  there=$(phone_files)
  [[ "$there" == *"  vault.db"$'\n'* && "$there" == *$'\n'end ]] || stop "the library on the phone could not be read"
  for f in vault.db vault.db-journal vault.db-shm vault.db-wal; do
    [[ "$there" != *"  $f"$'\n'* ]] || from_phone "files/$f" >"$dir/$f" || match=no
  done
  # The app may have come back in between and folded its side file in. Then the files fit no single moment.
  [ "$there" = "$(cd "$dir" && shasum -a 256 vault.db vault.db-* 2>>"$LOG"; echo end)" ] || match=no
  [ "$there" = "$(phone_files)" ] || match=no
  echo "PROOF $1: $match"
  [ "$match" = yes ] || stop "the copy is not the library of the phone: one file is cut, or the app came back. Run the step again"
  fold_closed
  magic=$(head -c 4 "$dir/vault.db-wal" 2>/dev/null | od -An -tx1 | tr -d ' \n')
  case $magic in '' | 377f0682 | 377f0683) ;; *) stop "the side file of the library is none of SQLite's: what it holds cannot be read" ;; esac
  # SQLite makes -shm again from the other two. This opens the second copy; the first stays as it came.
  mkdir "$dir/open" && for f in "$dir/vault.db" "$dir/vault.db-journal" "$dir/vault.db-wal"; do [ ! -e "$f" ] || cp "$f" "$dir/open/" || stop "the disk of this Mac is full"; done
  (cd "$dir" && sq open/vault.db ".backup 'one.db'") || stop "SQLite could not read the copy"
}

before_backup_fold() {
  phone
  if good fold && [ -e "$S/fold.installed" ]; then stop "the new version is on the phone already; the copy from before it is whole and stays"; fi
}
do_backup_fold() {
  phone
  rm -f "$S/fold.ok" "$S/fold.installed" "$S/suites.at"
  new_folder fold
  pull backup_files_match
  proof "$dir/one.db" || stop "this copy does not count; nothing new may go on the phone"
  keep fold "$(printf %s "$serial" | hash)" $(cd "$dir" && ls vault.db vault.db-* one.db 2>/dev/null)
}

before_fold_install() { fold_ready; clean_tree; }
do_fold_install() {
  local apk said why
  fold_ready
  echo "PROOF built_from: $(git rev-parse --short HEAD)"
  gradle :androidApp:assembleDebug :androidApp:assembleDebugAndroidTest
  close_fold
  if [ ! -e "$S/fold.installed" ]; then
    [ "$(phone_files)" = "$(tail -n +3 "$S/fold.ok" | grep -v '  one.db$'; echo end)" ] || stop "the library on the phone has changed since the copy: run backup-fold again"
  fi
  for apk in debug/androidApp-debug.apk androidTest/debug/androidApp-debug-androidTest.apk; do
    said=$("$ADB" -s "$serial" install -r -t "androidApp/build/outputs/apk/$apk" </dev/null 2>&1) || said="$said failed"
    echo "$said" >>"$LOG"
    if ! grep -q '^Success' <<<"$said" || grep -q ' failed$' <<<"$said"; then
      why=$(grep -oE 'INSTALL_[A-Z_]+' <<<"$said" | head -1)
      [[ "$why" != *UPDATE_INCOMPATIBLE* ]] || stop "the app on the phone has another signature ($why). Leave it on the phone: its recordings would go with it"
      stop "the phone did not take the app (${why:-no reason given}). Leave the one that is there"
    fi
    touch "$S/fold.installed" || stop "the install could not be noted"
  done
  echo "PROOF fold_install: ok"
}

put() { # <file> <name in the app's cache>
  "$ADB" -s "$serial" shell -T "run-as $PKG sh -c 'cat > cache/$2'" <"$1" >>"$LOG" 2>&1
  [ "$(as_app "sha256sum cache/$2")" = "$(hash <"$1")  cache/$2" ] || stop "cache/$2 on the phone is not the file of this Mac: is the phone full?"
}
# The generated file is small for its length. Thirty hours in the shape of a real recording are read beside it. The case on the phone
# asks for thirty hours to the sample, so what is too much goes into the pre-skip of the head.
real_shape() { # <file> <new file>
  python3 -I - "$1" "$2" 2>>"$LOG" <<'EOF'
import shutil, struct, sys
sys.dont_write_bytecode = True
sys.path.insert(0, "tools/proof")
from plaud_shape import AUDIO, page, read_pages
source, out = sys.argv[1:]
with open(source, "rb") as f:
    head = next(read_pages(f))
    size = f.tell()
    f.seek(0, 2)
    f.seek(max(0, f.tell() - 200_000))
    tail = f.read()
last, end, at = None, None, tail.find(b"OggS\0")
while at >= 0 and at + 27 <= len(tail):
    _, granule, serial = struct.unpack("<BqI", tail[at + 5:at + 18])
    if serial == AUDIO:
        last = granule
    table = tail[at + 27:at + 27 + tail[at + 26]]
    end = at + 27 + len(table) + sum(table)
    at = end if tail[end:end + 5] == b"OggS\0" else -1
too_much = last - 30 * 3600 * 48_000
assert head.body[:8] == b"OpusHead" and end == len(tail) and 0 <= too_much < 65536
new = page(head.flags, head.granule, AUDIO, 0, head.lacing, head.body[:10] + struct.pack("<H", too_much) + head.body[12:])
assert len(new) == size
shutil.copyfile(source, out)
with open(out, "r+b") as f:
    f.write(new)
EOF
}

before_fold_perf_file() { fold_ready; fold_installed; }
do_fold_perf_file() {
  local f real="$S/real-shape.ogg" ms='' bad=0
  fold_ready
  gradle :shared:jvmTest --tests '*TranscriptBudgetTest*' --rerun
  for f in vault.db audio-30h.ogg; do [ -s "shared/build/perf/$f" ] || stop "TranscriptBudgetTest has run and shared/build/perf/$f is not there"; done
  close_fold
  as_app 'if [ -e cache/vault.db-wal ]; then : > cache/vault.db-wal; fi' # a killed run leaves it, and SQLite would read it into the new library
  put shared/build/perf/vault.db vault.db
  if real_shape "$PRIVATE/material/thirty-hours.ogg" "$real"; then
    put "$real" audio-30h.ogg
    if run_suite perf.TranscriptPerfTest loadThirtyHourAudio; then
      ms=$(from_phone cache/perf-result.txt | tr -d '\r' | sed -n 's/^PROOF load_30h_file_ms: \([0-9][0-9]* target=3000 met=[a-z]*\)$/\1/p')
    fi
    [ -n "$ms" ] || bad=1
    echo "PROOF load_real_shape_ms: ${ms:-failed} bytes=$(wc -c <"$real" | tr -d ' ')"
  else
    echo "MEASUREMENT UNAVAILABLE: load_real_shape_ms: needs material/thirty-hours.ogg, whole and thirty hours long, in the private phase folder (tools/proof/material.py)"
  fi
  put shared/build/perf/audio-30h.ogg audio-30h.ogg # last, so the suites read this one
  for f in vault.db audio-30h.ogg; do echo "PROOF perf_file $f: bytes=$(wc -c <"shared/build/perf/$f" | tr -d ' ') same=yes"; done
  return "$bad"
}

# One suite on the phone, or one case of it. Sets ran. It passes when every case that started ended with 0, none was skipped, the run
# closed by itself and, for a suite, as many cases ran as its source has.
run_suite() { # <suite> [case]
  local out="$S/suite.txt" want=1 verdict
  [ -n "${2:-}" ] || want=$(grep -cE '^[[:space:]]*@Test([^A-Za-z]|$)' "$CASES/${1//.//}.kt")
  shell "am instrument -w -r -e class $PKG.$1${2:+#$2} $PKG.test/androidx.test.runner.AndroidJUnitRunner" >"$out"
  cat "$out" >>"$LOG"
  verdict=$(awk '
    /^INSTRUMENTATION_STATUS: test=/ { name = $0 }
    /^INSTRUMENTATION_STATUS_CODE: / { if ($2 == 1) started++; else if ($2 == 0 && !(name in seen)) { seen[name]; passed++ } }
    /^INSTRUMENTATION_CODE: / { code = $2 }
    /FAILURES!!!|INSTRUMENTATION_FAILED|Process crashed/ { bad++ }
    END { print passed + 0, (!bad && code == -1 && started == passed) ? "ok" : "failed" }' "$out")
  ran=${verdict% *}
  [ "$verdict" = "$want ok" ] && [ "$want" -gt 0 ]
}

before_fold_suites() {
  local f state
  fold_ready
  fold_installed
  for f in vault.db audio-30h.ogg; do
    [ -s "shared/build/perf/$f" ] && [ "$(as_app "sha256sum cache/$f")" = "$(hash <"shared/build/perf/$f")  cache/$f" ] || stop "cache/$f on the phone is not the made-up one: run fold-perf-file first"
  done
  # ponytail: the lock is read from the names that Android versions have used; the suites check it again with Android's own call.
  state=$(shell 'dumpsys power; dumpsys window')
  grep -q 'mWakefulness=Awake' <<<"$state" && ! grep -qE '(isKeyguardShowing|mKeyguardShowing|mShowingLockscreen|mDreamingLockscreen|isStatusBarKeyguard)=true' <<<"$state" ||
    stop "the phone is asleep or locked: unlock it and leave it on"
}
do_fold_suites() {
  local suite first bad=0
  fold_ready
  shell 'date -u +%Y-%m-%dT%H:%M:%S' >"$S/suites.at" # by the clock of the phone, as in perf-result.txt
  for suite in $SUITES; do
    if run_suite "$suite"; then echo "PROOF suite $suite: tests=$ran result=ok"; else echo "PROOF suite $suite: tests=$ran result=failed"; bad=1; fi
  done
  first=$(perf_result | head -1)
  fresh "$first" || { first="older than this step"; bad=1; }
  echo "PROOF perf_result_started: $first"
  return "$bad"
}
perf_result() { from_phone cache/perf-result.txt | tr -d '\r'; }
fresh() { # <first line of perf-result.txt>: a time, and not before the last fold-suites
  local at LC_ALL=C
  at=$(cat "$S/suites.at") && [ -n "$at" ] && [[ "$1" =~ $UTC ]] && [[ ! "$1" < "$at" ]]
}

before_fold_facts() {
  fold_ready
  [ -s "$S/suites.at" ] || stop "there are no numbers yet: run fold-suites first"
}
do_fold_facts() {
  local open=0 before perf k
  fold_ready
  before=$dir
  new_folder now
  pull copy_files_match
  facts "$dir/one.db" "$before/one.db"
  need_recordings
  need runs_done -ge 1 "one finished run is needed"
  need runs_unfinished -eq 0 "a run has not finished: open the app, wait for it, run the step again; if it stays so, leaving the app stopped it"
  perf=$(perf_result)
  fresh "${perf%%$'\n'*}" || stop "perf-result.txt is not there or older than the last fold-suites"
  echo "PROOF perf_result_started: ${perf%%$'\n'*}"
  perf=$(tail -n +2 <<<"$perf")
  for k in $NUMBERS; do
    if [ "$(grep -cE "^PROOF $k: [0-9.]+( [a-z]+=[0-9a-z.]+)*$" <<<"$perf")" = 1 ]; then grep "^PROOF $k: " <<<"$perf"; else echo "NOT YET: $k: perf-result.txt does not have it once"; open=1; fi
  done
  [ "$(grep -c . <<<"$perf")" = 7 ] || { echo "NOT YET: perf-result.txt does not hold the seven numbers and nothing else"; open=1; }
  return "$open"
}

# ---- One step
step=${1:-}
[ "$#" -eq 0 ] || shift
case $step in
  --print) [ "$#" -eq 0 ] || usage; printf %s "$PLAN"; exit ;;
  --do) # the part that tools/evidence.sh keeps; only from below, after the checks
    step=${1:-}
    [ -n "$step" ] && [ "${SESSION_STEP:-}" = "$step" ] || usage
    shift
    "do_${step//-/_}" "$@"
    exit ;;
  score) ;;
  *) [ "$#" -eq 0 ] && [[ "$step" =~ ^[a-z-]+$ ]] && grep -q "^$step: " <<<"$PLAN" || usage ;;
esac
case $step in
  backup-mac) claim="Mac backup" ;; mac-build) claim="Mac build" ;; quit-facts) claim="Quit during a run" ;; mac-facts) claim="Mac facts" ;;
  score) claim="D-21 two real windows" ;;
  backup-fold) claim="Fold backup" ;; fold-install) claim="Fold install" ;; fold-perf-file) claim="Fold files" ;; fold-suites) claim="Fold suites" ;; fold-facts) claim="Fold facts" ;;
esac
case $step in score) file=$RAW/d21-real.md ;; *fold*) file=$RAW/operator-fold.md ;; *) file=$RAW/operator-mac.md ;; esac

awk -v step="$step: " '/^OPERATOR/ { told = told $0 "\n"; next } index($0, step) == 1 { printf "%s%s\n", told, $0; exit } { told = "" }' <<<"$PLAN"
(umask 077 && mkdir -p "$S") || stop "no private folder"
mkdir "$S/lock" 2>/dev/null || stop "another step is running. If you are sure that none is, take away the empty folder 'lock' in the private session folder"
trap 'rmdir "$S/lock"' EXIT
echo "== $step $(date -u +%Y-%m-%dT%H:%M:%SZ)" >>"$LOG"
"before_${step//-/_}" "$@" # a step that may not begin leaves the evidence as it is
[ -f "$file" ] || { mkdir -p "$RAW" && echo "VERDICT: PENDING: the session has not taken place" >"$file"; }
SESSION_STEP=$step tools/evidence.sh "$file" "$claim" -- bash tools/proof/session.sh --do "$step" "$@"
rc=$?
[ "$rc" -eq 3 ] || tools/evidence-block.sh "$file" "$claim"
exit "$rc"
