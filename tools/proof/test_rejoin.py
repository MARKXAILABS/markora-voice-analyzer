"""Self-check for rejoin.py: made-up databases with the app's own tables. Runs through the Python command of #c-12-gates.
Prints `ok <name>` per case and ends non-zero at the first failure."""
import gzip
import json
import re
import sqlite3
import struct
import subprocess
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
SCHEMA = HERE.parent.parent / "shared" / "schemas" / "com.markxailabs.markora.db.VaultDatabase" / "2.json"

MARK = "zorblax"
# Two parts that both heard 40 s to 60 s, joined at 50 s. A word every 500 ms. The second part has a voice sample of 2 s in front. Its
# one word, at 44 s, lies on the unpaired word of `same_sound_is_counted` and is no partner of it: nothing of a sample is talk.
OVERLAP, CUT, EARLIER_END, END = 40_000, 50_000, 60_000, 100_000
SAMPLE, SAMPLE_FROM = 2_000, 43_700
EARLIER_SPANS = [{"role": "CORE", "srcStartMs": 0, "srcEndMs": EARLIER_END}]
LATER_SPANS = [{"role": "SAMPLE", "srcStartMs": SAMPLE_FROM, "srcEndMs": SAMPLE_FROM + SAMPLE},
               {"role": "OVERLAP", "srcStartMs": OVERLAP, "srcEndMs": EARLIER_END}, {"role": "CORE", "srcStartMs": EARLIER_END, "srcEndMs": END}]


def word(at, text=None, who=0, ms=300):
    return (at, at + ms, text or f"{MARK}{at}", who)


def talk(start, end):
    return [word(at, who=at // 5_000 % 2) for at in range(start, end, 500)]


def without(words, start, end):
    return [w for w in words if not start <= w[0] < end]


def more(words, *extra):
    return sorted([*words, *extra])


def packed(line):
    """The text of a line and its words as the app packs them: offsets count UTF-16 units."""
    text, out = "", b""
    for start, end, one, _ in line:
        text += " " if text else ""
        at = len(text.encode("utf-16-le")) // 2
        text += one
        out += struct.pack("<4i", at, len(text.encode("utf-16-le")) // 2, start, end)
    return text, out


def lines(words):
    """A line for each turn."""
    out = []
    for w in words:
        if not out or out[-1][-1][3] != w[3]:
            out.append([])
        out[-1].append(w)
    return out


def answer(words, to_upload):
    heard = [{"word": "other", "punctuated_word": t, "start": (a + to_upload) / 1000, "end": (b + to_upload) / 1000, "speaker": who} for a, b, t, who in words]
    return gzip.compress(json.dumps({"metadata": {"duration": 60}, "results": {"utterances": [{"words": heard[:7]}, {"words": []}, {"words": heard[7:]}]}}).encode())


def write(path, earlier, later, old, new, *, done=True, runs=("old", "new"), cut=None, voices=lambda who: who):
    """The copy that the mode `rebuild` makes. `old` and `new` are the words of the lines; `voices` names the speakers of the new run."""
    con = sqlite3.connect(path)
    for table in json.loads(SCHEMA.read_text())["database"]["entities"]:
        con.execute(table["createSql"].replace("${TABLE_NAME}", table["tableName"]))
    con.execute("INSERT INTO recording (id, sourceKind, sourceKey, title, recordedAtMs, discoveredAtMs) VALUES (?,?,?,?,?,?)",
                (f"{MARK}-r", "PLAUD", MARK, f"{MARK} title", 1, 1))
    at = SAMPLE - OVERLAP  # from the recording to the second upload, behind its sample
    for n, gz in enumerate((answer(earlier, 0), answer([(300 - at, 700 - at, f"{MARK}sample", 5), *later], at))):
        con.execute("INSERT INTO provider_request (id, recordingId, deviceId, provider, payloadKey, state, uploadMs, startedAtMs, responseGz)"
                    " VALUES (?,?,?,?,?,?,?,?,?)", (f"{MARK}-q{n}", f"{MARK}-r", "d", "deepgram", f"{MARK}-k{n}", "DONE", 1, 1, gz))
    con.execute("INSERT INTO provider_request (id, recordingId, deviceId, provider, payloadKey, state, uploadMs, startedAtMs)"
                " VALUES (?,?,?,?,?,?,?,?)", (f"{MARK}-lost", f"{MARK}-r", "d", "deepgram", f"{MARK}-k0", "LOST", 1, 1))
    mine = {"prevEnd": sum(w[0] < CUT for w in earlier), "nextStart": 1 + sum(w[0] < CUT for w in later), "atMs": CUT}
    for run, words, name in (("old", old, lambda who: who), ("new", new, voices)):
        if run not in runs:
            continue
        tid = f"{MARK}-t" if run == "old" else f"again-{MARK}-t"
        con.execute("INSERT INTO transcript (id, recordingId, audioSha256, deviceId, provider, model, language, params, createdAtMs, completedAtMs)"
                    " VALUES (?,?,?,?,?,?,?,?,?,?)", (tid, f"{MARK}-r", "ab" * 32, "d", "deepgram", "nova-3", "multi", "p", 1, 2 if run == "new" and done else None))
        for n, (spans, seam) in enumerate(((EARLIER_SPANS, None), (LATER_SPANS, mine if run == "old" else {**mine, **(cut or {})}))):
            con.execute("INSERT INTO transcript_chunk VALUES (?,?,?,?,?,?)", (tid, n, json.dumps(spans), 1, f"{MARK}-k{n}", json.dumps({"seam": seam, "voices": []})))
        for i, line in enumerate(lines(words)):
            voice = f"{MARK}-{run}-{name(line[0][3])}"
            con.execute("INSERT OR IGNORE INTO speaker (id, recordingId, ordinal, name) VALUES (?,?,?,?)", (voice, f"{MARK}-r", 1, f"{MARK} name"))
            text, words_ = packed(line)
            con.execute("INSERT INTO transcript_segment (transcriptId, idx, startMs, endMs, speakerId, text, words) VALUES (?,?,?,?,?,?,?)",
                        (tid, i, line[0][0], line[-1][1], voice, text, words_))
    con.commit()
    con.close()


def rejoin(path, name="some-run"):
    r = subprocess.run([sys.executable, "-I", str(HERE / "rejoin.py"), str(path), name], capture_output=True, text=True)
    return r.returncode, r.stdout + r.stderr


def facts(path):
    code, out = rejoin(path)
    assert code == 0, out
    got = [line.removeprefix("PROOF some-run_").split(": ", 1) for line in out.splitlines()]
    assert all(line.startswith("PROOF some-run_") for line in out.splitlines()) and len(dict(got)) == len(got), out
    return dict(got)


def joined(earlier, later):
    """Today's words: each part on its side of the cut."""
    return [w for w in earlier if w[0] < CUT] + [w for w in later if w[0] >= CUT]


ALL = talk(0, EARLIER_END), talk(OVERLAP, END)
CLEAN = {"seams": "1", "seams_cut_elsewhere": "0", "lost": "0", "added": "0", "doubled": "0", "same_sound": "0", "order_kept": "yes", "voices_one_to_one": "yes"}


def expect(path, **other):
    f = facts(path)
    count = {k: f.pop(k) for k in ("words_before", "words_after")}
    assert f == {**CLEAN, **other}, f
    return count


def finds_both_runs(tmp):
    words = joined(*ALL)
    write(tmp / "v.db", *ALL, words, words)
    assert expect(tmp / "v.db") == {"words_before": str(len(words)), "words_after": str(len(words))}
    refused = [dict(runs=("old",)), dict(runs=("new",)), dict(runs=()), dict(done=False)]
    for n, how in enumerate([*refused, dict(no_line=True)]):
        write(tmp / f"{n}.db", *ALL, [] if how.pop("no_line", False) else words, words, **how)
        code, out = rejoin(tmp / f"{n}.db")
        assert code == 2 and out.startswith("REFUSED ") and len(out.split()) > 4 and len(out.splitlines()) == 1, (n, code, out)
        assert MARK not in out and "again-" not in out, out
    write(tmp / "cut.db", *ALL, words, words, cut={"atMs": CUT + 1})
    expect(tmp / "cut.db", seams_cut_elsewhere="1")


def counts_what_was_added(tmp):
    earlier, later = ALL
    hole = without(earlier, 44_000, 45_500)
    write(tmp / "later.db", hole, later, joined(hole, later), joined(earlier, later))
    n = len(joined(hole, later))
    assert expect(tmp / "later.db", added="3", seam_1="from_later=3 from_earlier=0") == {"words_before": str(n), "words_after": str(n + 3)}
    hole = without(later, 53_000, 54_000)
    write(tmp / "earlier.db", earlier, hole, joined(earlier, hole), joined(earlier, later))
    expect(tmp / "earlier.db", added="2", seam_1="from_later=0 from_earlier=2")


def a_lost_word_is_counted(tmp):
    words = joined(*ALL)
    write(tmp / "v.db", *ALL, words, words[:30] + words[31:])
    assert expect(tmp / "v.db", lost="1")["words_after"] == str(len(words) - 1)


def a_doubled_word_is_counted(tmp):
    # The earlier part has the word at 43,500; the later one heard it at 44,800, in the pause of the earlier one, with other signs.
    earlier = more(without(ALL[0], 43_500, 46_500), word(43_500, "Twice,"))
    for at, doubled in ((44_800, "1"), (45_500, "1"), (45_501, "0")):
        x = word(at, "twice")
        later = more(without(ALL[1], 43_500, 46_500), x)
        old = joined(earlier, later)
        write(tmp / f"{at}.db", earlier, later, old, more(old, x))
        f = facts(tmp / f"{at}.db")
        assert (f["added"], f["doubled"], f["seam_1"]) == ("1", doubled, "from_later=1 from_earlier=0"), (at, f)
    # A word that both hid, each on its side of the cut, and that came back from both.
    earlier = more(without(ALL[0], 48_500, 51_500), word(50_200, "both"))
    later = more(without(ALL[1], 48_500, 51_500), word(49_500, "both"))
    old = joined(earlier, later)
    write(tmp / "both.db", earlier, later, old, more(old, word(50_200, "both"), word(49_500, "both")))
    f = facts(tmp / "both.db")
    assert (f["added"], f["doubled"], f["seam_1"]) == ("2", "2", "from_later=1 from_earlier=1"), f


def a_changed_order_is_seen(tmp):
    words = joined(*ALL)
    write(tmp / "v.db", *ALL, words, words[:30] + [words[31], words[30]] + words[32:])
    assert facts(tmp / "v.db")["order_kept"] == "no"


def same_sound_is_counted(tmp):
    # `beside` is a word that the earlier part has before its pause. The later part heard `x` in the pause and, when paired, `beside` too.
    for name, beside, paired, same in (("near", 44_000, False, "1"), ("paired", 44_000, True, "0"), ("far", 43_600, False, "0")):
        shown, x = word(beside, "five"), word(44_800, "5")
        earlier = more(without(ALL[0], 43_500, 46_500), shown)
        later = more(without(ALL[1], 43_500, 46_500), x, *([word(beside + 200, "5ive")] if paired else []))
        old = joined(earlier, later)
        write(tmp / f"{name}.db", earlier, later, old, more(old, x))
        expect(tmp / f"{name}.db", added="1", same_sound=same, seam_1="from_later=1 from_earlier=0")


def merged_voices_are_seen(tmp):
    words = joined(*ALL)
    write(tmp / "new-ids.db", *ALL, words, words, voices=lambda who: f"other-{1 - who}")
    expect(tmp / "new-ids.db")
    write(tmp / "merged.db", *ALL, words, words, voices=lambda who: "one")
    expect(tmp / "merged.db", voices_one_to_one="no")
    half = [w if w[0] < 30_000 or w[3] else (*w[:3], 7) for w in words]
    write(tmp / "split.db", *ALL, words, half)
    expect(tmp / "split.db", voices_one_to_one="no")


def never_writes(tmp):
    words = joined(*ALL)
    write(tmp / "v.db", *ALL, words, words)
    before = (tmp / "v.db").read_bytes()
    facts(tmp / "v.db")
    assert (tmp / "v.db").read_bytes() == before and [p.name for p in tmp.iterdir()] == ["v.db"]
    assert rejoin(tmp / "absent.db")[0] == 1 and not (tmp / "absent.db").exists(), "the tool made a database"


def no_text_in_output(tmp):
    hole = without(ALL[0], 44_000, 45_500)
    write(tmp / "v.db", hole, ALL[1], joined(hole, ALL[1]), joined(*ALL))
    code, out = rejoin(tmp / "v.db")
    assert code == 0 and "PROOF some-run_added: 3" in out, out
    assert MARK not in out and "again-" not in out and str(tmp) not in out, out


def no_text_on_error(tmp):
    words = joined(*ALL)
    (tmp / f"{MARK}.db").write_text(f"{MARK} is no database, and it is longer than a header of one hundred signs" * 3)
    broken = {
        "blob": f"UPDATE transcript_segment SET words = '{MARK}'", "answer": "UPDATE provider_request SET responseGz = x'0102'",
        "none": "UPDATE provider_request SET state = 'LOST'", "spans": f"UPDATE transcript_chunk SET spans = '{MARK}'",
        "stitch": f"UPDATE transcript_chunk SET stitch = '{MARK}'",
    }
    for name, sql in broken.items():
        write(tmp / f"{name}.db", *ALL, words, words)
        with sqlite3.connect(tmp / f"{name}.db") as con:
            con.execute(sql)
        con.close()
    for args in ((tmp / f"{MARK}.db",), (tmp / f"{MARK}-absent.db",), (tmp / "blob.db", f"{MARK} name"), *((tmp / f"{name}.db",) for name in broken)):
        code, out = rejoin(*args)
        assert code == 1, (code, out)
        assert re.fullmatch(r"ERROR \w+\n", out), out  # the name of the error alone: what else it says could be text


CASES = (finds_both_runs, counts_what_was_added, a_lost_word_is_counted, a_doubled_word_is_counted, a_changed_order_is_seen, same_sound_is_counted,
         merged_voices_are_seen, never_writes, no_text_in_output, no_text_on_error)

if __name__ == "__main__":
    for test in CASES:
        with tempfile.TemporaryDirectory() as d:
            test(Path(d).resolve())
        print(f"ok {test.__name__}", flush=True)
