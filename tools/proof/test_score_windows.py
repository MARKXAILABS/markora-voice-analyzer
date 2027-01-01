"""Self-check for score_windows.py: made-up databases with the app's own tables. Runs through the Python command of #c-12-gates.
Prints `ok <name>` per case and ends non-zero at the first failure."""
import importlib.util
import json
import sqlite3
import struct
import subprocess
import sys
import tempfile
from pathlib import Path

sys.dont_write_bytecode = True
HERE = Path(__file__).resolve().parent
ROOT = HERE.parent.parent
SCHEMA = ROOT / "shared" / "schemas" / "com.markxailabs.markora.db.VaultDatabase" / "2.json"
_spec = importlib.util.spec_from_file_location("harness", ROOT / "tools" / "stt-eval" / "eval.py")
harness = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(harness)

MARK = "zorblax"
WORD_MS = 200
STEP_MS = 250
MINUTE = 60_000


def stamp(n):
    return f"{n:015d}-0000-device"


def token(i):
    """Words that stay apart after the harness has folded them."""
    return "".join("bdgklmnprst"[i // 11 ** k % 11] + "aiu"[(i + k) % 3] for k in range(3))


def timed(words, start_ms):
    return [(start_ms + i * STEP_MS, w) for i, w in enumerate(words)]


def packed(line):
    """The text of a line and its words as the app packs them: offsets count UTF-16 units."""
    text, out = "", b""
    for ms, word in line:
        text += " " if text else ""
        at = len(text.encode("utf-16-le")) // 2
        text += word
        out += struct.pack("<4i", at, len(text.encode("utf-16-le")) // 2, ms, ms + WORD_MS)
    return text, out


def run(machine, shown=None, hlc=None, done=True, voices=("a",)):
    """One run. `shown` is its corrected text, when it was on screen while it was corrected."""
    return {"machine": machine, "shown": shown, "hlc": hlc, "done": done, "voices": voices}


def write(path, recordings):
    con = sqlite3.connect(path)
    for table in json.loads(SCHEMA.read_text())["database"]["entities"]:
        con.execute(table["createSql"].replace("${TABLE_NAME}", table["tableName"]))
    for r, rec in enumerate(recordings):
        rid = f"{MARK}-recording-{r}"
        con.execute("INSERT INTO recording (id, sourceKind, sourceKey, title, userTitle, recordedAtMs, discoveredAtMs) VALUES (?,?,?,?,?,?,?)",
                    (rid, "PLAUD", f"{MARK}-key-{r}", f"{MARK} title", f"{MARK} my title", rec["at"], 1))
        for config, one in rec["runs"].items():
            tid = f"{MARK}-run-{r}-{config}"
            con.execute("INSERT INTO transcript VALUES (?,?,?,?,?,?,?,?,?,?,?)", (
                tid, rid, "ab" * 32, "device", "deepgram", "nova-3", "multi" if config == "C2" else "hi",
                harness.query(config) if config in ("C2", "C3") else "language=en", 1, 2 if one["done"] else None, one["hlc"]))
            for voice in one["voices"]:
                con.execute("INSERT OR IGNORE INTO speaker VALUES (?,?,?,?,?)", (f"{rid}-{voice}", rid, 1, f"{MARK} name", stamp(1)))
            for i, line in enumerate(one["machine"]):
                machine = packed(line)
                shown = packed(one["shown"][i]) if one["shown"] else machine
                con.execute("INSERT INTO transcript_segment (transcriptId, idx, startMs, endMs, speakerId, text, words, machineText, machineWords)"
                            " VALUES (?,?,?,?,?,?,?,?,?)",
                            (tid, i, line[0][0], line[-1][0] + WORD_MS, f"{rid}-{one['voices'][i % len(one['voices'])]}", *shown,
                             *(machine if one["shown"] else (None, None))))
        for e, (start, hlc, revoked) in enumerate(rec["edits"]):
            con.execute("INSERT INTO transcript_edit VALUES (?,?,?,?,?,?,?,?,?)",
                        (f"{MARK}-edit-{r}-{e}", rid, start, start + WORD_MS, f"{MARK} before", f"{MARK} after", "batch", hlc, revoked))
    con.commit()
    con.close()


def score(path, *minutes):
    r = subprocess.run([sys.executable, "-I", str(HERE / "score_windows.py"), str(path), *map(str, minutes)], capture_output=True, text=True)
    return r.returncode, r.stdout + r.stderr


def facts(path, *minutes):
    code, out = score(path, *minutes)
    assert code == 0, out
    return dict(line.removeprefix("PROOF ").split(": ", 1) for line in out.splitlines() if line.startswith("PROOF "))


def refuses(path, minutes, word):
    code, out = score(path, *minutes)
    assert (code, out) == (2, f"REFUSED {word}\n"), (code, out)


def window(minute, right, wrong_c2, wrong_c3, shown="C2", at=1, bad="vovo"):
    """A recording whose window holds the words `right`. Each setting got its first n of them wrong."""
    start = minute * MINUTE
    texts = {"C2": timed([bad if i < wrong_c2 else w for i, w in enumerate(right)], start),
             "C3": timed([("vivi" if bad == "vovo" else bad * 9) if i < wrong_c3 else w for i, w in enumerate(right)], start)}
    runs = {c: run([t], [timed(right, start)] if c == shown else None, stamp(10 if c == shown else 5)) for c, t in texts.items()}
    return {"at": at, "runs": runs, "edits": [(start, stamp(20), None)]}


def finds_both_runs(tmp):
    right = [token(i) for i in range(20)]
    newer, older = window(1, right, 4, 2, at=900), window(3, right, 8, 10, shown="C3", at=100)
    # Neither counts: one has a single setting, the other never finished its second one.
    single = {"at": 950, "runs": {"C2": run([timed(right, 0)], hlc=stamp(5))}, "edits": []}
    open_ = window(1, right, 1, 1, at=960)
    open_["runs"]["C3"] |= {"done": False, "hlc": None}
    write(tmp / "v.db", [older, single, newer, open_])
    f = facts(tmp / "v.db", 1, 3)
    assert f["windows"] == "2"
    assert (f["w1_c2_wer_skel_pct"], f["w1_c3_wer_skel_pct"]) == ("20.0000", "10.0000"), f
    assert (f["w2_c2_wer_skel_pct"], f["w2_c3_wer_skel_pct"]) == ("40.0000", "50.0000"), f
    assert (f["w1_reference_run"], f["w2_reference_run"]) == ("C2", "C3"), f
    # Pooled is errors over words of both, not the mean of two percentages.
    assert (f["c2_wer_skel_pct"], f["c3_wer_skel_pct"]) == ("30.0000", "30.0000"), f


def minutes_follow_the_setting(tmp):
    """The first minute is that of the recording that shows C2, whether that one is the newer or the older."""
    right, other = [token(i) for i in range(20)], [token(i) for i in range(20, 40)]

    def replaced(rec, minute):
        """One word was replaced in the other recording's minutes too ("Replace all"), so the wrong order would be scored as well."""
        for one in rec["runs"].values():
            one["machine"].append(timed(["vovo", *other[1:]], minute * MINUTE))
            if one["shown"]:
                one["shown"].append(timed(other, minute * MINUTE))
        rec["edits"].append((minute * MINUTE, stamp(20), None))
        return rec

    for name, mixed_at, hindi_at in (("newer", 9, 1), ("older", 1, 9)):
        write(tmp / f"{name}.db", [replaced(window(1, right, 8, 1, at=mixed_at), 20), replaced(window(20, right, 8, 1, shown="C3", at=hindi_at), 1)])
        f = facts(tmp / f"{name}.db", 1, 20)
        assert (f["w1_reference_run"], f["w2_reference_run"]) == ("C2", "C3"), (name, f)
        assert (f["c2_wer_skel_pct"], f["c3_wer_skel_pct"], f["c3_windows_won"], f["c3_beats_default"]) == ("40.0000", "5.0000", "2", "yes"), (name, f)
    # Nothing says which minute belongs to which.
    for config in ("C2", "C3"):
        write(tmp / f"{config}.db", [window(1, right, 8, 1, shown=config, at=9), window(20, right, 8, 1, shown=config, at=1)])
        refuses(tmp / f"{config}.db", (1, 20), f"SAME_SETTING shown={config}")


def scores_a_corrected_window(tmp):
    at = 2 * MINUTE
    # A sign that takes two units in UTF-16, a word that C2 wrote in the other script, and two words that were heard wrong.
    shown = ["\N{GRINNING FACE}", "कल", "number", "bada", "gili"]
    # Words whose middle lies just before the window or exactly at its end are in no count, and every text has other ones there.
    before, after = at - WORD_MS // 2 - 1, at + 5 * MINUTE - WORD_MS // 2
    last = at + 5 * STEP_MS
    rec = {"at": 9, "edits": [(at + 3 * STEP_MS, stamp(20), None), (at + 4 * STEP_MS, stamp(20), None)], "runs": {
        "C2": run([[(before, "dada")], timed(["\N{GRINNING FACE}", "kal", "number", "bodo", "gulu"], at), [(last, "kumu"), (after, "didi")]],
                  [[(before, "nana")], timed(shown, at), [(last, "kumu"), (after, "nini")]], stamp(10), voices=("a", "b")),
        "C3": run([[(before, "tata")], timed(["कल", "number", "bodo", "gili", "kumu"], at + STEP_MS) + [(after, "titi")]], hlc=stamp(5)),
    }}
    write(tmp / "v.db", [rec, window(0, [token(i) for i in range(5)], 0, 0, shown="C3")])
    f = facts(tmp / "v.db", 2, 0)
    assert f["reference"] == "corrected_run" and f["w1_reference_words"] == "5", f
    # Without script two of five and one of five are wrong. Letter for letter C2 has the word in the other script as well.
    assert (f["w1_c2_wer_skel_pct"], f["w1_c3_wer_skel_pct"]) == ("40.0000", "20.0000"), f
    assert (f["w1_c2_wer_strict_pct"], f["w1_c3_wer_strict_pct"]) == ("60.0000", "20.0000"), f
    # `kal number bada gili kumu` is 25 signs long; C2 has four of them wrong, C3 two.
    assert (f["w1_c2_cer_skel_pct"], f["w1_c3_cer_skel_pct"]) == ("16.0000", "8.0000"), f
    assert (f["w1_c2_speakers"], f["w1_c3_speakers"]) == ("2", "1"), f
    assert (f["w2_c2_wer_skel_pct"], f["w2_c3_wer_skel_pct"]) == ("0.0000", "0.0000"), f
    assert "cannot show a difference of 1 point" in score(tmp / "v.db", 2, 0)[1]


def reference_is_the_corrected_run(tmp):
    right = [token(i) for i in range(20)]
    other = window(0, right, 1, 1, shown="C3", at=1)

    rec = window(1, right, 4, 0, at=9)
    write(tmp / "a.db", [rec, other])
    f = facts(tmp / "a.db", 1, 0)
    assert (f["w1_reference_run"], f["w1_c2_wer_skel_pct"], f["w1_c3_wer_skel_pct"]) == ("C2", "20.0000", "0.0000"), f

    # The other run was made current after the correction: its text with the carried edit is on screen now.
    rec = window(1, right, 4, 0, shown="C3", at=9)
    rec["runs"]["C2"]["hlc"] = stamp(21)
    write(tmp / "b.db", [rec, other])
    refuses(tmp / "b.db", (1, 0), "REFERENCE_MOVED window=1")

    # Corrected again after the switch. The first correction was replaced by the second one, and still says what was on screen.
    rec["edits"] = [(MINUTE, stamp(20), stamp(30)), (MINUTE, stamp(30), None)]
    write(tmp / "c.db", [rec, other])
    refuses(tmp / "c.db", (1, 0), "REFERENCE_MOVED window=1")

    # A third setting was on screen while it was corrected: neither of the two is the reference.
    rec = window(1, right, 4, 0, at=9)
    rec["runs"]["EN"] = run([timed(right, MINUTE)], hlc=stamp(15))
    write(tmp / "d.db", [rec, other])
    refuses(tmp / "d.db", (1, 0), "REFERENCE_OTHER_SETTING window=1")

    # A correction elsewhere, before the switch, has nothing to do with this window.
    rec = window(1, right, 4, 0, at=9)
    rec["edits"].append((20 * MINUTE, stamp(3), None))
    write(tmp / "e.db", [rec, other])
    facts(tmp / "e.db", 1, 0)


def window_without_correction_refused(tmp):
    right = [token(i) for i in range(20)]
    write(tmp / "a.db", [window(1, right, 4, 0, at=9), window(2, right, 4, 0, shown="C3", at=1)])
    refuses(tmp / "a.db", (1, 9), "WINDOW_NOT_CORRECTED window=2")
    refuses(tmp / "a.db", (8, 2), "WINDOW_NOT_CORRECTED window=1")
    # The window is five minutes long and the edit is at its first moment.
    refuses(tmp / "a.db", (1, 3), "WINDOW_NOT_CORRECTED window=2")
    # Taken back: nothing is corrected.
    taken_back = window(2, right, 4, 0, shown="C3", at=1)
    taken_back["edits"] = [(2 * MINUTE, stamp(20), stamp(22))]
    write(tmp / "b.db", [window(1, right, 4, 0, at=9), taken_back])
    refuses(tmp / "b.db", (1, 2), "WINDOW_NOT_CORRECTED window=2")


def single_run_refused(tmp):
    right = [token(i) for i in range(20)]
    one = window(1, right, 4, 0, at=9)
    del one["runs"]["C3"]
    write(tmp / "a.db", [one, window(2, right, 4, 0, at=1)])
    refuses(tmp / "a.db", (1, 2), "SINGLE_RUN recordings=1")
    write(tmp / "b.db", [window(i, right, 4, 0, at=i) for i in (1, 2, 3)])
    refuses(tmp / "b.db", (3, 2), "MORE_THAN_TWO recordings=3")


def verdict_follows_the_harness(tmp):
    right = [token(i) for i in range(1000)]
    cases = [
        ("better", (100, 79), (100, 79), {}, "yes", "2"),
        ("just", (100, 80), (100, 80), {}, "no", "2"),
        ("one", (200, 100), (100, 101), {}, "no", "1"),
        ("letters", (100, 79), (100, 79), {"bad": "momomo"}, "no", "2"),
    ]
    for name, first, second, how, beats, won in cases:
        write(tmp / f"{name}.db", [window(1, right, *first, at=9, **how), window(2, right, *second, shown="C3", at=1, **how)])
        f = facts(tmp / f"{name}.db", 1, 2)
        assert (f["c3_beats_default"], f["c3_windows_won"]) == (beats, won), (name, f)
        fewer = float(f["c3_cer_skel_pct"]) < float(f["c2_cer_skel_pct"])
        assert fewer == (name != "letters"), (name, f)
    source = (HERE / "score_windows.py").read_text(encoding="utf-8")
    assert "harness.challenger_wins(" in source and "def challenger_wins" not in source


def no_text_in_output(tmp):
    right = [MARK] + [token(i) for i in range(20)]
    write(tmp / "v.db", [window(1, right, 4, 2, at=9), window(2, right, 4, 2, shown="C3", at=1)])
    code, out = score(tmp / "v.db", 1, 2)
    assert code == 0 and "PROOF windows: 2" in out, out
    assert MARK not in out and token(7) not in out and "vovo" not in out and str(tmp) not in out, out
    moved = window(1, right, 4, 2, at=9)
    moved["runs"]["C2"]["hlc"] = stamp(21)
    write(tmp / "m.db", [moved, window(2, right, 4, 2, shown="C3", at=1)])
    code, out = score(tmp / "m.db", 1, 2)
    assert code == 2 and MARK not in out, out


def no_text_on_error(tmp):
    right = [MARK] + [token(i) for i in range(20)]
    write(tmp / "v.db", [window(1, right, 4, 2, at=9), window(2, right, 4, 2, shown="C3", at=1)])
    (tmp / f"{MARK}.db").write_text(f"{MARK} is no database, and it is longer than a header of one hundred signs" * 3)
    broken = sqlite3.connect(tmp / "v.db")
    (tmp / "blob.db").write_bytes((tmp / "v.db").read_bytes())
    broken.close()
    with sqlite3.connect(tmp / "blob.db") as con:
        con.execute("UPDATE transcript_segment SET words = x'0102', machineWords = ?", (MARK,))
    con.close()
    for args in ((tmp / "v.db", MARK, 2), (tmp / "v.db", 1), (tmp / "v.db", -1, 2), (tmp / f"{MARK}-absent.db", 1, 2), (tmp / f"{MARK}.db", 1, 2), (tmp / "blob.db", 1, 2)):
        code, out = score(*args)
        assert code == 1, (code, out)
        assert out.startswith("ERROR ") and len(out.splitlines()) == 1, out
        assert MARK not in out and "Traceback" not in out and str(tmp) not in out, out
    assert not (tmp / f"{MARK}-absent.db").exists(), "the tool made a database"


CASES = (finds_both_runs, minutes_follow_the_setting, scores_a_corrected_window, reference_is_the_corrected_run, window_without_correction_refused, single_run_refused,
         verdict_follows_the_harness, no_text_in_output, no_text_on_error)

if __name__ == "__main__":
    for test in CASES:
        with tempfile.TemporaryDirectory() as d:
            test(Path(d).resolve())
        print(f"ok {test.__name__}", flush=True)
