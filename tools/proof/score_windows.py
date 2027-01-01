"""Scores the default setting (C2) and Hindi alone (C3) on one corrected five-minute window in each of two recordings (03-CONTEXT D-21 part 2).

    <Python command of 03-CONTRACTS.md #c-12-gates> tools/proof/score_windows.py <vault.db> <minute in C2> <minute in C3>

The two recordings are those with a finished run in both settings; a minute is where its window starts. The first minute belongs to the one
that shows C2 (Mixed), the second to the one that shows C3 (Hindi), whatever their dates: that is what the operator sees. Both showing the
same is SAME_SETTING. The reference is the corrected text of the run on screen. So the score is taken BEFORE another run is made current:
after that, the screen shows the other run's words with the corrections carried over, and a score against them would favour that run. Then
the tool says REFERENCE_MOVED.

The database is only read. Output is numbers and fixed words, never text, a title or an id. Exit 0: scored; 2: refused, one word why; 1: error.
Speakers are counted, not scored: a correction changes words, and nobody says who really spoke.
"""
import importlib.util
import sqlite3
import struct
import sys
from contextlib import closing
from pathlib import Path

sys.dont_write_bytecode = True
_spec = importlib.util.spec_from_file_location("harness", Path(__file__).resolve().parent.parent / "stt-eval" / "eval.py")
harness = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(harness)

WINDOW_MS = 5 * 60_000
CONFIGS = ("C2", "C3")


class Refused(Exception):
    """Holds fixed words and numbers only."""


def spoken(con, run, start, machine):
    """[(word, speaker)] of a run whose middle lies in the window: what Deepgram wrote, or what the run shows now."""
    columns = "COALESCE(machineText, text), COALESCE(machineWords, words)" if machine else "text, words"
    out = []
    for speaker, text, packed in con.execute(f"SELECT speakerId, {columns} FROM transcript_segment WHERE transcriptId = ? ORDER BY idx", (run,)):
        units = text.encode("utf-16-le")  # the stored offsets count UTF-16 units
        for a, b, from_ms, to_ms in struct.iter_unpack("<4i", packed):
            if start <= (from_ms + to_ms) / 2 < start + WINDOW_MS:
                out.append((units[2 * a:2 * b].decode("utf-16-le"), speaker))
    return out


def recordings(con):
    """(id, {setting: run}) of every recording with a finished run in both settings."""
    settings = {harness.query(c): c for c in CONFIGS}
    found = {}
    for recording, run, params in con.execute(
            "SELECT recordingId, id, params FROM transcript WHERE completedAtMs IS NOT NULL ORDER BY recordingId, rowid"):
        found.setdefault(recording, {})[settings.get(params)] = run
    return [(r, runs) for r, runs in found.items() if all(c in runs for c in CONFIGS)]


def on_screen(con, both):
    """{setting: (recording, its runs, the run it shows, since when)}. A run of another setting is under None."""
    shown = {}
    for recording, runs in both:
        run, since = con.execute(
            "SELECT id, activeHlc FROM transcript WHERE recordingId = ? AND completedAtMs IS NOT NULL ORDER BY activeHlc DESC LIMIT 1", (recording,)).fetchone()
        config = next((c for c in CONFIGS if runs[c] == run), None)
        if config and config in shown:
            raise Refused(f"SAME_SETTING shown={config}")
        shown[config] = recording, runs, run, since
    return shown


def need_reference(con, recording, since, start, n):
    """The run that is on screen [since] then was there while the window was corrected."""
    # A later correction of the same words takes an edit out of force, so the first one is looked for among all of them.
    edits = con.execute("SELECT hlc, revokedHlc FROM transcript_edit WHERE recordingId = ? AND startMs < ? AND endMs >= ?",
                        (recording, start + WINDOW_MS, start)).fetchall()
    if all(revoked for _, revoked in edits):
        raise Refused(f"WINDOW_NOT_CORRECTED window={n}")
    if since > min(hlc for hlc, _ in edits):
        raise Refused(f"REFERENCE_MOVED window={n}")


def measure(con, minutes):
    """One entry per window: the setting of its reference, and for each setting the harness's counts."""
    both = recordings(con)
    if len(both) != len(minutes):
        raise Refused(f"{'SINGLE_RUN' if len(both) < len(minutes) else 'MORE_THAN_TWO'} recordings={len(both)}")
    shown = on_screen(con, both)
    out = []
    for n, (config, minute) in enumerate(zip(CONFIGS, minutes), 1):
        if config not in shown:
            raise Refused(f"REFERENCE_OTHER_SETTING window={n}")
        recording, runs, run, since = shown[config]
        start = minute * 60_000
        need_reference(con, recording, since, start, n)
        right = harness.words((text, None) for text, _ in spoken(con, run, start, machine=False))
        if not right:
            raise Refused(f"WINDOW_WITHOUT_WORDS window={n}")
        rows = {}
        for c in CONFIGS:
            heard = spoken(con, runs[c], start, machine=True)
            rows[c] = harness.clip_metrics(right, harness.words((text, None) for text, _ in heard))
            rows[c]["speakers"] = len({who for _, who in heard})
        out.append((config, rows))
    return out


def report(windows):
    def lines(prefix, rows):
        for c in CONFIGS:
            of = [r[c] for r in rows]
            for name, errors, length in (("wer_skel", "err_skel", "n_skel"), ("wer_strict", "err_strict", "n_strict"), ("cer_skel", "err_cer", "n_cer")):
                yield f"{prefix}{c.lower()}_{name}_pct: {harness.num(harness.pooled(of, errors, length) * 100, 4)}"
            yield f"{prefix}{c.lower()}_speakers: {sum(r['speakers'] for r in of)}"

    rows = [r for _, r in windows]
    out = [f"windows: {len(windows)}", "reference: corrected_run"]
    for n, (config, one) in enumerate(windows, 1):
        out += [f"w{n}_reference_run: {config}", f"w{n}_reference_words: {one[config]['n_skel']}", *lines(f"w{n}_", [one])]
    wer = {c: harness.pooled([r[c] for r in rows], "err_skel", "n_skel") for c in CONFIGS}
    cer = {c: harness.pooled([r[c] for r in rows], "err_cer", "n_cer") for c in CONFIGS}
    per_window = {n: {c: harness.pooled([r[c]], "err_skel", "n_skel") for c in CONFIGS} for n, r in enumerate(rows)}
    wins = harness.challenger_wins("C2", "C3", wer, cer, per_window)
    out += [*lines("", rows), f"c3_windows_won: {sum(w['C3'] < w['C2'] for w in per_window.values())}", f"c3_beats_default: {'yes' if wins else 'no'}",
            "limit: two windows can show a clear loser, but they cannot show a difference of 1 point"]
    return [f"PROOF {line}" for line in out]


def main(args):
    try:
        path, *minutes = args
        minutes = [int(m) for m in minutes]
        if len(minutes) != 2 or min(minutes) < 0:
            raise ValueError
        with closing(sqlite3.connect(f"{Path(path).resolve().as_uri()}?mode=ro", uri=True)) as con:
            con.execute("BEGIN")  # one moment of the library, also while the app writes
            lines = report(measure(con, minutes))
    except Refused as e:
        print(f"REFUSED {e}")
        return 2
    except Exception as e:  # its message could hold text, a path or an id
        print(f"ERROR {type(e).__name__}")
        return 1
    print("\n".join(lines))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
