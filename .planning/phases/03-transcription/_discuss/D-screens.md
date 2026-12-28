# Phase 3 (Transcription): screens, player and scope edges

Lens: D-15, D-16, D-17, D-18, D-19, D-22, D-23, plus D-05, D-06 and D-12 where they show on screen.
Read against the tree on 2026-12-28 (branch from b862e7d). Behaviour and structure only; looks belong to the UI-spec.

Path prefixes: `CM/` = `shared/src/commonMain/kotlin/com/markxailabs/markora/`,
`JC/` = `shared/src/jvmCommonMain/kotlin/com/markxailabs/markora/`,
`DM/` = `desktopApp/src/jvmMain/kotlin/com/markxailabs/markora/desktop/`,
`AM/` = `androidApp/src/main/kotlin/com/markxailabs/markora/`.

Words used below:
- **Line**: one row of the transcript on screen, one speaker, with a start and an end time. Normally one Deepgram utterance.
- **Machine text**: the line as Deepgram returned it. Never changed (01-CONTEXT D-12).
- **Edited text**: the user's text for that line, stored next to the machine text. Null when never edited.
- **Effective text**: edited text if present, else machine text. This is what screens, search and later phases read.
- **Run**: one finished transcription of a recording. Exactly one run per recording is the one on screen.

---

## Six problems in today's code that this phase will hit

Found by reading, not by running. Each needs a plan item.

1. **A failed transcription cannot be retried with today's `enqueue`.** `JobDao.enqueue` ends in `requeueIfNotSafe`, whose
   SQL re-queues only recordings whose audio is *not* safe (`CM/db/JobDao.kt:51`, `:54-62`). Every recording we transcribe
   is safe, so Retry would do nothing. Transcription needs its own re-queue statement.
2. **The whole library and detail recompose on every position tick.** `LibraryPanes` reads `playerState`
   (`JC/ui/shell/AdaptiveShell.kt:227`) and builds a new `DetailActions` each time (`:326`). Android ticks every 250 ms
   (`AM/player/AndroidPlayer.kt:25`); the Mac publishes after every output write (`DM/player/DesktopPlayer.kt:294`). A
   transcript placed there without care recomposes with it.
3. **The detail body is a `verticalScroll` column** (`CM/ui/detail/RecordingDetail.kt:267-281`). A lazy list cannot be
   nested in it. The title and metadata must become the first item of the lazy list.
4. **The detail pane takes keyboard focus on every mouse press** (`RecordingDetail.kt:328-340`) and treats Space and the
   arrow keys as player keys (`:341-358`). A text field inside that pane may lose focus when clicked, or toggle playback
   while the user types. Editing and find are the first text fields to live there.
5. **`AndroidPlayer` drops commands sent before its controller connects.** `control` is a no-op while `controller` is null
   (`AndroidPlayer.kt:134-139`), and the shell applies the saved speed right after creating the player
   (`AdaptiveShell.kt:137-140`). By reading, the saved speed is lost on a cold Android start. Skip-silence would be lost
   the same way.
6. **On Android a Plaud file is copied whole on every load** (`AndroidPlayer.kt:182-190`, `AM/player/PlaybackService.kt:39-45`).
   At about 15.36 MB per hour (02-CONTEXT "Specific Ideas") a 30-hour file is about 460 MB copied before playback starts.
   That breaks "seeks smoothly" for the first tap, not for later ones. See D-15.

---

## D-15: Transcript view, current line, tap-to-seek

**Selected:**

**What the user can do.** Scroll the whole transcript; tap a word to move playback there; tap a line's time to go to the
start of the line; see which line is being spoken; let the list follow playback, stop that by scrolling, and return with
one control ("Back to current line"). A line menu offers: Play from here, Edit, Copy text, and, on an edited line, "Use
Deepgram's text".

**Tap rule: a tap moves the position and never starts sound.** Playing keeps playing from the new place; paused stays
paused. If the recording is not loaded, it is loaded, moved there and left paused. "Play from here" in the line menu does
both. Reason: a stray tap while reading must not play a private meeting aloud.

**State holder.** New `JC/app/TranscriptController.kt`, one per app, built by `AppGraph` beside `LibraryController`. It
never owns a player; the shell passes the player's state in, as it already does for `LibraryController.play`.

| State | Lives in | Notes |
|---|---|---|
| Open recording, its current run, load status | `TranscriptController` | Observes only the small "which run is current" row as a Room Flow |
| Line index: id, start, end, speaker, edited flag for every line, sorted by start | `TranscriptController`, primitive arrays | Loaded once per run; no text in it |
| Text and words of the lines near the screen | `TranscriptController`, pages of 64 lines, last 12 pages kept | Loaded with plain suspend queries |
| Speaker names | `TranscriptController`, small map from a Room Flow | See D-17 |
| Current line | Derived, never stored | Below |
| Following on/off, scroll position | Composable state in the transcript pane | Not persisted in this phase |
| Position, status, speed | `Player.state`, unchanged | |

**Paging.** `LazyColumn` with `count = index.size` and `key = line id`. A row whose page is not loaded shows an empty row of
fixed height and asks for its page. Pages for the visible range plus one page each side are loaded ahead. Before a jump
(tap, seek, find result, follow) the target page is loaded first and the scroll happens after, so a jump never lands on
blank rows. No paging library: `androidx.paging` is not in the catalog (`gradle/libs.versions.toml`), and an index plus a
small page cache is less code than its adapter.

Do not observe the lines table as a Flow. Room re-emits a query on any write to its table, so one edit would re-read the
transcript. The controller is the only writer of edits, so it updates the affected page itself. A finished run arrives
through the small observed row, and the index is then reloaded.

**Line length is capped at 60 words.** Deepgram starts a new utterance after a pause of 0.8 s by default, so one person
talking without a pause makes one very long utterance. Lines are cut at a speaker change, then at an utterance end, then,
above 60 words, at the last sentence end, or at 60 if there is none. The cut happens once, when the run is stored.
Expected size at 30 hours: 270,000 words in roughly 15,000 to 30,000 lines (estimate, not measured). Tests use 30,000.

**Current line.** `TranscriptIndex.lineAt(positionMs)` is a binary search for the last line whose start is at or before the
position (about 15 comparisons for 30,000 lines). It runs on every position the player publishes, then
`distinctUntilChanged()`, so the UI hears about it only when the line changes. During a pause between lines the previous
line stays current. Before the first line there is none. When another recording is loaded, there is none. No new timer.
Android's 250 ms tick means the highlight is at most 250 ms late (0.5 s of audio at 2x), which is acceptable for a line.
Word-by-word highlight is not built: criterion 4 asks for the line.

**The current line must not change text size, weight or width.** A weight change re-wraps the line and makes the list jump
at every line change. The current-line signal has to be a mark beside the text plus a semantics state ("now playing"), not
colour alone. The existing SELECTED language uses weight 600 (02-UI-SPEC "State Languages"), so it cannot be reused as is.

**Tap to time.** A line's text is built by joining its words with one space, so each word's character range is known by
construction and never searched for. The tap gives a character offset through `TextLayoutResult.getOffsetForPosition`; a
binary search over word starts gives the word; its start time is the seek target. A tap between words takes the word
before. Words use Deepgram's `punctuated_word`. Edited lines: see D-16. Screen readers get "Play from here" as a custom
action on the row, since single words inside one text node cannot be focused.

**Recomposition rule.** The transcript pane receives the controller and a `StateFlow<Int>` for the current line. It never
receives `PlayerState` or `DetailActions`. Reading the position moves down into `PlayerBar`.

**Android load time for long files.** Keep the copied playback file when the same recording is loaded again: name the copy
by its audio hash and reuse it if whole, instead of the single `current.ogg` (`AndroidPlayer.kt:57`). The code's own note
names the full fix, a data source that reads the Opus pages in place (`AndroidPlayer.kt:182-183`). Decide by measurement: if
first load of the 30-hour file on the Fold takes more than 3 s, build that data source in this phase. If copies are kept
by hash they add up in the cache folder, and removing them needs a no-delete marker; the in-place source avoids both, so
it is the preferred route as soon as the 3 s limit is missed.

**Budgets that define "smooth"** (30-hour proof file, 270,000 words, 30,000 lines):

| Measure | Budget | Where measured |
|---|---|---|
| Open the transcript to first text on screen | 500 ms Mac, 1 s Fold | jvmTest timing; Fold device run |
| Load one page | 30 ms at the 95th percentile | jvmTest and Fold |
| `lineAt` | under 0.05 ms | jvmTest |
| Transcript row compositions caused by 100 position updates inside one line | 0 | Compose UI test with a counter |
| Lines whose text is held in memory after scrolling end to end | at most 12 x 64 = 768 | jvmTest |
| Fast scroll, 30 s, frames later than their deadline | under 1%, none over 100 ms | Fold: frame statistics on a release-type build. Mac: frame-time log in the packaged app |
| Tap a word at hour 29 to position reached | 300 ms once loaded | Both, by log |
| First load of the 30-hour file on the Fold | 3 s | Fold |

The budgets are my targets, not measured facts. The first long-transcript plan measures and records them. Fold runs are
bundled into one session with the operator; Mac timing runs stay hidden (standing rules).

**Rationale:** Criterion 3 needs 30 hours smooth on both apps and criterion 4 needs highlight and tap-to-seek (ROADMAP Phase
3). Recomposition is the likeliest cause of jank (problem 2), so it is a contract, not a tip. `LibraryController` is
already 513 lines and is a list state holder; putting transcript paging there would mix two lifetimes.

**Claude's discretion:** page size and cache size within the memory budget; placeholder height; whether follow animates for
near jumps; exact split order inside a long line.

---

## D-16: Editing and find-and-replace

**Selected:**

**Edit one line at a time, in place.** Edit from the line menu, or double-click on the Mac. The row becomes a text field with
Save and "Keep as it was". A draft is also saved when the user opens another line, leaves the recording, or the app goes to
the background. Only Escape or "Keep as it was" drops it. Follow stops while editing; playback continues and the player bar
stays usable.

**What an edit is.** An edit writes `editedText` (plus an HLC stamp) on the line. The machine text and its words stay as they
were. "Use Deepgram's text" sets `editedText` back to null. Saving text equal to the machine text also stores null. An
edited line carries an "Edited" mark: glyph plus word, never colour alone. HLC stamps are needed now: 02-CONTEXT D-15
rules that HLC columns land in the same migration as the field the UI makes editable.

**Tap-to-seek on an edited line.** Match the edited words to the machine words in order (longest common subsequence within the
line, at most 60 words, so it is cheap). Matched words keep their exact time. New words share the time between their
matched neighbours evenly. A pure function in `CM/`, run when the page loads; nothing extra is stored.

**Undo.** `TranscriptController` keeps the last 50 operations of this session for the open recording. Each holds the line ids
and their previous `editedText`. Undo is offered in a snackbar after each save or replace, in the overflow, and as Cmd+Z on
the Mac. "Replace all" is one operation. No redo. After a restart the per-line "Use Deepgram's text" still works, so no
machine text is ever out of reach.

**Find and replace.**
- Scope: the effective text of the open recording. Not titles, speaker names, other recordings or summaries.
- Opens from the detail overflow and with Cmd+F. Shows the number of matches and "3 of 41", next and previous.
- Actions: "Replace" (this match) and "Replace all 41".
- One option: "Whole words", off at first. Case is ignored. There is no match-case switch and no regular expressions.
- Search runs in Kotlin off the main thread, streaming line texts, 200 ms after typing stops. SQLite's `LIKE` ignores case
  only for ASCII. Both sides are normalised to NFC before comparing, so the two encodings of nukta letters match. The
  Kotlin word-boundary check must count combining marks as part of a word, or Hindi words split in the middle.
- A match that crosses two lines is not found. Say so in the plan, not on screen.
- Replace all is one database transaction. It writes `editedText` through the same path as a manual edit. An empty
  replacement is allowed.
- Find stays open during playback; follow is off while it is open.

**Trap for the planner:** the no-delete scan bans the letters "or" followed by white space and "replace", in any case, with
no word boundary (`scripts/no-delete-scan.sh`, the `[Oo][Rr]...[Rr][Ee][Pp]...` pattern). A code string such as "Search for
replacements" or "Find or replace" fails CI, as does "replace into". Write "Find and replace".

**If a new run lands while a draft is open.** The save does not go to a dead line id. It is applied to the current run with
the same carry-over function as D-12, for that one line. Editing is never blocked by a running transcription.

**Focus.** While any text field in the detail has focus, the pane's player keys and its focus grab are off (problem 4).
Escape closes the field and gives the keys back.

**Rationale:** Verbatim storage is locked (01-CONTEXT D-12), and 02-CONTEXT D-10 already uses this shape for titles (`title` and
`userTitle`, with "Use original title"). An overlay fits the no-delete rules: nothing is overwritten. Room's existing
`saving` wrapper (`JC/app/LibraryController.kt:253-261`) shows how a refused write is reported; reuse the pattern.

**Claude's discretion:** snackbar wording; whether the find bar sits above the list or in the top bar; undo depth.

Not in this phase: moving a line to another speaker, splitting or joining lines, editing times. No requirement asks for
them (STT-04, STT-07).

---

## D-12: What an edited transcript looks like after a re-transcription

The storage is the data architect's. This is the behaviour the user must see.

**Selected:**
- **The user's edit always wins.** After a new run, every edited line still shows the user's text, still marked "Edited".
  Everything else shows the new run.
- **How edits move.** Edits are carried by time, not by line number. An edit covers the time span of the line it was made on.
  In the new run, the words whose midpoint falls in that span become one line that carries the edited text; new lines that
  straddle the edge are cut there. If the new run has no words in the span, the line still exists with the edited text.
  One pure function: `carryEdits(newLines, edits)`. It runs in the same transaction that makes the new run current, so no
  edit saved up to that moment can be missed.
- **Speaker names stay** with the same person. The match (by shared speaking time between old and new run) is D-08/D-12
  data work. On screen: a matched speaker keeps the name; an unmatched one appears as "Speaker N", never with a guessed name.
- **"Use Deepgram's text"** on a carried line shows the *new* run's text for that span. That is how the user picks up an
  improvement they had corrected by hand.
- **The old transcript stays on screen until the new one is complete.** The state reads "Transcribing again". A failed
  re-run leaves the old transcript current and untouched.
- **After it lands**, a snackbar says how much was kept: "Transcript updated. 12 edits and 3 speaker names kept."
- **Going back.** There is no version browser. "Transcribe again" with a setting that has already been paid for rebuilds from
  the kept raw answer, at no cost, and says "No charge: already transcribed with this setting". This depends on D-02 and
  D-13 keeping raw answers per setting. If they do not, going back is lost and this needs a second look.
- **"Transcribe again…"** is in the detail overflow. Its dialog shows the setting choice (D-14), the length, the estimated
  cost, and "Your edits and speaker names are kept".

**Rationale:** Criterion 5 and STT-06. Line numbers and utterance borders change between runs, so time is the only stable
anchor. The criterion's words "another provider" mean another Deepgram model or language: REQUIREMENTS STT-06 says so, and
other providers are out of scope.

**Claude's discretion:** tie-break when two edited spans overlap (the earlier start wins is fine); snackbar wording.

---

## D-17: Speaker rename

**Selected:**
- Tap a speaker label on any line to open the existing name dialog (`NameDialog`, used at `RecordingDetail.kt:294`), titled
  "Rename Speaker 2". Save changes that speaker everywhere in this recording.
- One row per speaker per recording holds the name and its HLC. Lines hold only the speaker's id. Labels are joined at draw
  time from the names map, so a rename writes one row and reloads no transcript page, at any length.
- An empty name returns to "Speaker 2". Numbers start at 1, in order of first appearance (Deepgram counts from 0).
- Two speakers may be given the same name. They then read as one person. This is the only way to repair one person split in
  two, and it is reversible.
- The label shows only on a line whose speaker differs from the line before; the index already has the speaker, so this
  needs no text. Speakers are told apart by the name in words, never by colour alone.
- Rename is undoable through the D-16 undo list.
- Find and replace does not touch names. Speaker identity across recordings is STT-08, already deferred.

**Rationale:** STT-04 ("updates everywhere in that recording"). The map join makes "everywhere" true by construction.

**Claude's discretion:** whether the overflow also gets a "Speakers" list. Skip it unless the UI-spec finds the label too
small to tap on the cover screen.

---

## D-18: Skip-silence and speed on both players

**Selected:**

**Speed:** already built on both hosts, 0.75x to 2x (`CM/player/Player.kt:33`). Only problem 5 needs fixing: `AndroidPlayer`
remembers the wanted speed and skip-silence and applies them when the controller connects.

**The interface gains one member:** `fun setSkipSilence(on: Boolean) {}`. Nothing else in `Player` or `PlayerState` changes.
Contract C-10 allows members to be added with defaults (02-CONTRACTS C-10; `Player.kt:5-7`). A default that does nothing
could hide a host that forgot it, so each host has a test that proves its override works. The on/off choice lives where speed
lives: `LocalPrefs` (new key `SKIP_SILENCE`, per device, off at first) and a `StateFlow` in `LibraryController`, applied by
the shell when the player is created (as `AdaptiveShell.kt:137-140` does for speed). The bar reads that flow.

**What counts as silence.** Real quiet in the audio, never "no words in the transcript". One set of constants in `CM/player/`,
used by both hosts: quiet lasting 1,000 ms or more is shortened to 300 ms. Media3's own defaults are 100 ms and a level of
1024 out of 32767 (read from the 1.11.1 class file). The first is too eager for speech, and the second is about -30 dBFS,
which a quiet voice across a room can fall under. Start the level at 512 and settle it by the test below.

**Android.** The UI holds a `MediaController`, which has no skip-silence call; `ExoPlayer.setSkipSilenceEnabled` exists only
inside the service (both checked in the 1.11.1 class files). So:
- `PlaybackService` builds its ExoPlayer with an audio sink whose processor chain contains a `SilenceSkippingAudioProcessor`
  made with our constants (five-argument constructor, passed to `DefaultAudioProcessorChain`).
- The session gets a callback that accepts one custom command, `SET_SKIP_SILENCE`, with a boolean, only from our own package.
  The service's comment says "transport controls only" (`PlaybackService.kt:71`); this is one more transport control.
- `AndroidPlayer.setSkipSilence` sends that command.
- Media3 keeps the reported position on the recording's own timeline and counts skipped frames in the sink
  (`getSkippedOutputFrameCount`). The device test must confirm this, because highlight and tap-to-seek rely on it.

**Mac.** The player's position is `anchor + played x speed` (`DM/player/DesktopPlayer.kt:222-225`). Dropping audio makes that
formula wrong, so the position logic has to change with it:
- A small silence finder sits between `PcmDecoder.read()` and Sonic in `PcmDecoder.stream` (`DM/player/PcmDecoder.kt:59-81`).
- At each skip, Sonic is flushed, so the next output frame is known to start at an exact source frame. The flush happens
  inside silence, so it is not heard.
- Each skip adds a pair (output frame, source frame). `frameNow()` uses the last pair already played instead of the single
  anchor. With no skips there is one pair and the result is the same as today.
- Turning it on or off restarts the stream at the current frame, the way a speed change does (`DesktopPlayer.kt:246-255`).

**Remaining time** in the bar stays recording time. It is not adjusted for skipping or speed.

**Rejected:**
- *Jumping between words with `seekTo`, in shared code.* It is one implementation and no interface change, and it is the
  tempting shortcut. But it would hide any speech Deepgram missed, exactly where the user needs to listen, and it would not
  work before transcription.
- *Reusing the D-09 upload-trim silence map.* It would tie playback to transcription, and that map is tuned to save money,
  not to be listened to.

**Rationale:** Criterion 4 and UI-01 require it. Contract C-10 froze the interface but named this extension point.

**Claude's discretion:** the numbers, within the T-S06 test; where the switch sits in `PlayerBar` (a labelled toggle with a
check mark, not colour alone; it must fit the 400 dp cover layout, which already wraps, `CM/ui/player/PlayerBar.kt:117-145`).

---

## D-19: Transcription states beside the Safe badge

**Selected:**

A second derived state, `TranscriptState`, in `CM/`, with a pure `deriveTranscriptState(...)` built like `deriveVaultState`
(`CM/vault/VaultState.kt:16-38`). Derived from the transcription job row and the "has a current run" fact. Never stored.

| State | Word on screen | When | Retry |
|---|---|---|---|
| NOT_STARTED | "Not transcribed" | Safe, no run, no job | "Transcribe" in the detail |
| QUEUED | "Transcript queued" | Job waiting, including between automatic retries | none; runs by itself |
| TRANSCRIBING | "Transcribing 40%", or "Transcribing" when there is one part | Job running | none |
| ON_HOLD | "Transcript on hold" | Key missing or refused, or no Deepgram credit | the banner's action |
| FAILED | "Transcript failed" | Automatic retries used up, or a permanent refusal | "Retry transcription" |
| DONE | "Transcribed" | A current run exists and no re-run is active | none |

- **Every word names the transcript**, so it can never be read as the state of the audio. "Waiting", "Paused" and "Needs
  attention" already belong to the vault (`CM/ui/VaultStateBadge.kt:19-30`). Each state gets a glyph whose shape is used by
  no other state, vault ones included.
- **Placement.** The vault badge stays. The transcript badge goes on its own line under it in the row's trailing column
  (`CM/ui/library/RecordingRow.kt:162-165`), and beside the vault badge in the detail metadata. It is hidden until the audio
  is safe, since nothing can be transcribed before that. So a row never shows two active processes, and the one progress
  bar at the bottom edge (`:167-174`) serves whichever is running.
- **Safe stays the audio's word.** A failed transcript never changes "Safe".
- **DONE is shown in quiet ink, not left out.** If it were left out, "no badge" could mean done or unknown.
- **Row summary for screen readers** (`rowSummary`, `:113-115`) gains the transcript word.
- **A re-run** keeps the old transcript open; the badge shows the re-run's state. If a re-run fails, the badge reads "Transcript
  failed" only in the detail card; the row goes back to "Transcribed", because the recording does have a transcript.
- **Detail.** When there is no transcript, a card stands where the transcript would be, with state, reason and action. The
  player bar is independent of it, so the user can listen while waiting.
- **Library query.** `observeLibraryRows` gets a second LEFT JOIN on `job` for the transcription kind. Today's join relies on
  at most one job row per recording and kind (`CM/db/RecordingDao.kt:155-169`). If the spine gives each re-run its own job
  row, the join must pick exactly one, or library rows double.
- **Filter.** Add one filter group, "Transcript": Not transcribed, In progress, Failed, Transcribed. The failure banner's "Show
  affected" uses it. Old saved filters still load, since unknown or missing values fall back (`JC/app/LocalPrefs.kt:66-80`).
- **Alerts.** Append new `AlertKind` values at the end only: Android notification ids are the enum's ordinals
  (`AM/work/WakeWorker.kt:66`). New kinds: TRANSCRIBE_BACKLOG, DEEPGRAM_KEY, DEEPGRAM_CREDIT, TRANSCRIPTS_FAILED.

"Summarising" from UI-03 is Phase 4. The enum gets no value for it now.

**Rationale:** Criterion 2 and UI-03. Phase 2's contract is glyph plus word, derived, never colour alone (02-CONTEXT D-13;
02-UI-SPEC "Vault State Contract").

**Claude's discretion:** glyph choice, ink, whether the cover screen stacks the badges under the title instead.

---

## D-05: What the user sees before money is spent

**Selected: new recordings are automatic; everything already in the library waits for one answer.**

- **Automatic from when.** The moment a Deepgram key is first saved on this device is stored as `transcribeFromMs`. A recording
  that enters the library after that (`recording.discoveredAtMs`) is queued as soon as its audio is safe. No question asked:
  STT-01 and criterion 1 say "automatically". Hidden duplicates (`duplicateOfId`) are never queued.
- **The backlog.** Safe recordings from before that moment are not queued. One banner in the library says, with real numbers:
  "21 recordings aren't transcribed. About 14 hours of audio, about US$4.40 at Deepgram." Actions: "Transcribe all…" and "Not
  now".
- **"Transcribe all…"** opens a confirmation with the count, total hours, estimated cost, upload size, and this sentence: "Your
  Deepgram account is charged, or its free credit is used." Confirm: "Transcribe 21 recordings".
- **"Not now"** clears the banner for good on this device. The recordings stay "Not transcribed", and each has a "Transcribe"
  button in its detail with its own cost line. A single recording needs no second dialog: the cost is on the card beside
  the button.
- **A stop for floods.** If automatic queueing would pass **36 hours of audio within 24 hours** (about US$11.23), the rest goes
  to the backlog banner instead. One recorder cannot produce more than 24 hours a day and the longest file is 30 hours, so
  normal use never meets this. A first sync of a large account, or a watched folder full of old files, does.
- **Estimate.** Length x US$0.0052 per minute, always with "about". Deepgram's pricing page listed that figure for Nova-3
  multilingual pre-recorded, pay as you go, on 2026-12-28. One hour is US$0.31, thirty hours US$9.36. Recordings with no
  known length are counted separately ("and 2 of unknown length"). This is a constant, not a cost meter; the meter is
  SET-03/SET-05 in Phase 4.
- **No key.** Recordings read "Transcript on hold", and one banner says "Add your Deepgram key to transcribe" with an action
  that opens Settings. Saving a key does not by itself spend anything on old recordings.
- **Two devices.** Only the device chosen under D-04 shows the backlog banner and queues by itself. The other must not offer
  "Transcribe all…", or the same 21 recordings can be paid for twice. Its detail says where transcription happens.

**Rationale:** STT-01 settles *new* recordings. Nothing settles the old ones, and the operator holds about 21 (brief, fact 10).
Asking once costs one tap; not asking spends money unasked.

**Claude's discretion:** exact copy; the flood limit's value; whether upload size is shown when D-03 allows any network.

---

## D-06: What the user sees when it fails

**Selected:**

| What happened | What the app does | What the user sees |
|---|---|---|
| No network, timeout before sending, 5xx, 429 | Retries by itself with the existing back-off (30 s doubling to 6 h, `JC/jobs/JobRunner.kt:135-148`) | "Transcript queued"; detail adds the reason and "Trying again at 14:32" and "Try now" |
| 401 or 403 | Holds every transcription; no attempts are used up | "Transcript on hold" and one banner: "Deepgram refused your key" → Settings |
| 402 (no credit) | Same hold | One banner: "Your Deepgram credit is used up" |
| 400, or the file cannot be read | Fails at once, no automatic retry | "Transcript failed", reason in plain words, "Retry transcription" |
| Retries used up | FAILED | Same, plus one library banner with the count and "Show affected" |
| Some parts of a long recording done, one failed | Keeps the finished parts | "28 of 31 parts are done and kept. Retry does only the rest." |
| Request sent, answer lost | Decided by D-01. If that leaves a case where a second charge is possible, it is never retried by itself | "We can't tell whether Deepgram charged for this. Trying again may cost about US$0.31." and "Try again anyway" |

- **"Retry transcription"** puts the job back to QUEUED with attempts at 0, keeps finished parts, and wakes the runner. It
  needs its own DAO statement (problem 1) with a test that uses a *safe* recording.
- **A key or credit hold ends by itself** after a key is saved or a test passes. For credit there is no signal, so "Try now"
  and a re-check on app open cover it. One shared cause gives one banner, never 21 failed rows.
- **Deepgram's own error text is never shown** (02-CONTEXT D-28). Category words and numbers only.
- **Playback, sync and downloads go on** during any transcription failure. Check one existing link: a wake skips *all* jobs
  when the Plaud account differs (`JC/app/AppGraph.kt:195-203`). Transcription does not depend on Plaud and should not stop
  there.
- **No partial transcript is shown.** The transcript appears when all parts are in, since speaker labels can still change
  before that.

402, 401, 403 and 429 are listed on Deepgram's errors page (read 2026-12-28). I found no statement there about whether a
failed request is billed, so no copy may claim "you were not charged".

**Rationale:** Criterion 2: "failed with a working retry", and no second charge.

**Claude's discretion:** copy; whether "Try now" appears in the row as well as the detail.

---

## D-22: The quick voice note

**Selected: its own small phase, directly after Phase 3 and before Phase 4.** Add it to the ROADMAP as Phase 3.1 "Quick voice
notes". Phase 3 builds nothing for it.

**First version:** press record in the app, speak, stop. The note lands in the library as a normal recording and is transcribed
like any other. The text can be copied with one tap.

**What it reuses, unchanged:**
- The importer and vault: the finished microphone file goes through the same checks, hash and read-only storage.
- The transcription job, states, retry and cost rules of this phase. A note is one short part.
- The transcript view, editing, rename and player.

**What it adds:**
- Microphone capture on both platforms, with permission prompts and a visible "recording" state. On the Mac that includes the
  packaged app's microphone entitlement; on Android, recording that continues with the screen off needs a foreground service,
  which Phase 2 avoided on purpose (02-CONTEXT D-30).
- A crash-safe recording file, so a note is not lost if the app dies while recording.
- A new `SourceKind` value. It is stored by name (`CM/db/Entities.kt:12-14`), so it needs no table change, but every `when` over
  it (`CM/ui/library/RecordingRow.kt:91-102`) and the filter chips must learn it.

**Not in the first version:** typing into other apps, a global hold-to-talk key, rewriting with a language model. These are
Notype's main features (its README describes dictation into whatever app is in front). They need macOS accessibility
permission and an Android keyboard service. They come later, if the operator misses them.

**Credit:** ideas only, no Swift code. Add an MIT credit line in `THIRD_PARTY.md` in that phase.

**Rationale:** Phase 3 already carries ten requirements and the hardest proof in the MVP. Microphone capture shares no code
with transcription, and it is the only new permission and background-work risk. Placing it right after means it gets
transcription, retry and editing for free. The work-in-progress cap (two open phases) also argues against widening Phase 3.

**Claude's discretion:** phase number and name.

---

## D-23: The "clean" view

**Selected: not in this phase. It stays where it is.** REQUIREMENTS lists it as STT-09 under "v1.x", and the ROADMAP "Later"
section repeats that. A governing document has already decided it.

**A fact the operator should know: our "exact" transcript already lacks "uh" and "um".** Deepgram strips those two when
`filler_words` is not set, and our locked request does not set it (evidence/G2-stt.md:1). Its page lists the option for
English only. So for English a good part of the "clean" view is already what we show. The transcript screen must not be
labelled "verbatim" or "exact".

**What it would need later:**
- A decision on whether to send `filler_words=true`, which changes the locked request and needs a re-score.
- For Hindi and Hinglish fillers ("matlab", "yaani", "toh"), a language model, since these are real words that only
  sometimes mean nothing. That needs the Phase 4 Claude plumbing and budget.
- A third text per line (machine, edited, clean) with a switch. Effective text stays the source for edits and citations.

**What Phase 3 must do for it:** nothing. Keeping machine text and words untouched is enough.

**Rationale:** Phase 4 already plans a language-model correction pass (STT-05). A clean view is a natural neighbour of that, not
of this phase.

**Claude's discretion:** none.

---

## What this slice needs from the other architects

| From | Need |
|---|---|
| D-11 data | Lines sorted by start, with a stable id and a position number. Machine text and words readable per page of 64 lines in one query. Index columns readable without text. Edited text and HLC on or beside the line. Speaker id per line |
| D-11 data | One small row saying which run is current for a recording, observable alone |
| D-02, D-13 | Raw answers kept per setting, so "Transcribe again" with an old setting is free |
| D-04 | One fact per device: does this device transcribe by itself |
| D-01 | Whether an "unsure if charged" case can exist |
| D-07 | Parts done and parts total in the job's progress columns, for the percentage and "28 of 31" |
| D-09 | Word times in original-audio time before storage. The screen never converts |

---

## Trust contracts

Numbered T-S to avoid clashing with Phase 2's T-01 to T-19.

| Contract | What must hold | How it is proven |
|---|---|---|
| T-S01 | The current line is right for any position | jvmTest: `lineAt` against a simple linear scan, for 10,000 random positions on 30,000 lines, plus before-first, between-lines and after-last |
| T-S02 | A position tick inside a line recomposes no transcript row | Compose UI test: composition counter stays at 0 over 100 ticks |
| T-S03 | The transcript is never held whole | jvmTest: scroll 30,000 lines end to end; cached text never exceeds the page limit |
| T-S04 | A tap lands on the tapped word | Compose UI test: tap the drawn box of known words in English, Hindi and mixed lines, on the first and a wrapped row; the player gets that word's start |
| T-S05 | A tap never starts sound | Compose UI test with the fake player in the paused, playing and not-loaded states |
| T-S06 | Skip-silence never removes a word | Both hosts, on clips with word times and quiet speech: no skipped range covers any word. Mac in the audio CI lane; Android in the device suite |
| T-S07 | The position stays true while skipping | Both hosts: audio with a click after each long pause; reported position at each click within 150 ms of its real time, at 1x and 2x |
| T-S08 | Speed and skip-silence survive a cold start and a fold | Android device test: set both, recreate, read them from the service |
| T-S09 | Machine text never changes | jvmTest: hash machine text and words before and after edit, replace all, undo and a new run |
| T-S10 | Edits and names survive a new run | jvmTest: edits at a line start, middle and end, across moved borders, and in a span the new run left empty. All edited texts are present once each |
| T-S11 | Replace all is one step | jvmTest: a failure half-way leaves nothing changed; one undo restores every line |
| T-S12 | Typing never drives the player | Compose UI test on the Mac: click into the edit field and the find field, type a space and arrow keys; text changes and the player gets no call |
| T-S13 | Retry works on a safe recording | jvmTest: FAILED job, safe audio, tap Retry; the job runs again and finished parts are not sent again |
| T-S14 | No spending without a yes | jvmTest: 21 old recordings and a new key give 0 requests; confirm gives 21; the flood limit holds the rest back |
| T-S15 | No state relies on colour | Test over the enum: every vault and transcript state has its own glyph and its own word |
| T-S16 | Transcript text stays out of logs and state strings | Extend the existing privacy test with a planted transcript sentence and speaker name. New row and state classes override `toString` as `RecordingRowModel` does |
| T-S17 | The D-15 budgets hold | Timing tests on the Mac; one Fold session for frames, load and seek, recorded as evidence |

---

## Canonical references

- `.planning/ROADMAP.md`, Phase 3 criteria 2 to 5; `.planning/REQUIREMENTS.md` STT-04, 06, 07, 11, UI-01, UI-03, and STT-09 (v1.x)
- `02-CONTRACTS.md` C-05 (jobs), C-08 (logs), C-10 (player), C-13 (controllers, routes), C-16 (scan)
- `02-CONTEXT.md` D-10, D-13, D-15, D-20 to D-22, D-28, D-30; `02-UI-SPEC.md` "Emphasis Map", "State Languages", "Vault State Contract", "Recording detail pane"
- `CM/player/Player.kt:5-35`; `CM/ui/player/PlayerBar.kt:60-145`
- `DM/player/DesktopPlayer.kt:211-308`; `DM/player/PcmDecoder.kt:55-83`
- `AM/player/AndroidPlayer.kt:79-176`; `AM/player/PlaybackService.kt:63-96`
- `CM/ui/detail/RecordingDetail.kt:209-368`; `JC/ui/shell/AdaptiveShell.kt:133-140, 200-234, 323-355`
- `CM/ui/library/RecordingRow.kt:45-176`; `CM/ui/VaultStateBadge.kt`; `CM/vault/VaultState.kt`; `CM/library/LibraryQuery.kt:14-55`
- `CM/db/JobDao.kt:20-62`; `CM/db/RecordingDao.kt:155-204`; `JC/jobs/JobRunner.kt`; `JC/app/AppGraph.kt:173-205`
- `JC/app/LibraryController.kt:73-103, 181-190, 253-261, 333-390`; `JC/app/LocalPrefs.kt:24-95`; `JC/core/Hlc.kt`
- `RecordingRoute.atMs` (`CM/app/Routes.kt`) is defined but not read by the shell (`AdaptiveShell.kt:171-174`). Phase 4 citations will use it. The "go to this time" function built for word taps is the one it should call
- Deepgram docs, read 2026-12-28: filler words, utterances, utterance split, errors, pricing

---

## Open questions

**For the operator (one):**
1. The recordings already in the library: this design asks once, with a cost estimate, before transcribing them. No document
   decides it. STT-01 covers only new ones. The brief lists it as unanswered (D-05).

**Technical, to be measured, not asked:**
2. Does focus really jump out of a text field in the detail on a mouse click (problem 4)? Test before building the editor.
3. The silence level for quiet, far-away voices (T-S06).
4. How long the Fold takes to load the 30-hour file for the first time, which decides the in-place reader.
5. Does Media3's reported position stay exact while skipping (T-S07)?

**Already decided by a document, so not questions:** clean view is later (REQUIREMENTS STT-09); the player interface may be
extended (C-10); "another provider" means another Deepgram setting (STT-06); new recordings transcribe automatically (STT-01).

---

## The three calls I am least sure of

1. **Our own silence settings instead of Media3's defaults.** They need a custom audio sink on Android and a tuned level. If the
   test shows the defaults are safe for quiet voices, use them on Android and match them on the Mac.
2. **Carrying edits by time span with a word-midpoint rule.** Right for ordinary turns. Weakest where people talk over each
   other, where a word can land in the wrong speaker's line.
3. **The 36-hour flood limit.** It protects against a surprise bill but is a second rule next to "new is automatic". If the
   operator prefers plain automatic, it is one constant to remove.
