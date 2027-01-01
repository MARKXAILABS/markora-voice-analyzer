"""Compares a run with the same run joined again from its stored answers (03-CONTRACTS.md #c-09-pure, step 3), in numbers.

    <Python command of 03-CONTRACTS.md #c-12-gates> tools/proof/rejoin.py <vault.db of the run joined again> <name>

The file is the copy that `tools/proof/run.sh <name>-seam rebuild <name>` makes: it holds the run `<id>` and, beside it, `again-<id>`.
What was lost or added, and the order, come from the words of the lines alone. At which seam an added word came in comes from the answers.
`doubled` is not independent of the rule, which holds a word back by its letters too: it shows that the code does what the rule says.
`same_sound` is for the reader and no check: a word that was moved and spelled in another way would be among them.

The database is only read. Output is numbers and fixed words, never text, a title or an id. Exit 0: compared; 2: refused; 1: error.
"""
import gzip
import json
import math
import re
import sqlite3
import struct
import sys
import unicodedata
from collections import Counter, defaultdict
from contextlib import closing
from difflib import SequenceMatcher
from pathlib import Path

TWICE_MS = 2_000
PARTNER_MS = 300
NEAR_MS = 1_000


class Refused(Exception):
    """Holds fixed words only."""


def both_runs(con):
    """(the run as it was, the run joined again). `rebuild` takes the completion from the first one, so that is whole when it has lines."""
    again = con.execute("SELECT id, completedAtMs FROM transcript WHERE id LIKE 'again-%'").fetchall()
    if len(again) != 1:
        raise Refused("there is no single run that was joined again")
    new, completed = again[0]
    if completed is None:
        raise Refused("the run that was joined again is not complete")
    old = new.removeprefix("again-")
    if not con.execute("SELECT count(*) FROM transcript WHERE id = ?", (old,)).fetchone()[0]:
        raise Refused("the run as it was is not in this file")
    if not con.execute("SELECT count(*) FROM transcript_segment WHERE transcriptId = ?", (old,)).fetchone()[0]:
        raise Refused("the run as it was has no line")
    return old, new


def spoken(con, run):
    """What the machine wrote, in the order of the lines: [(text, start, end)], and the speaker of each word."""
    words, who = [], []
    for speaker, text, packed in con.execute(
            "SELECT speakerId, COALESCE(machineText, text), COALESCE(machineWords, words) FROM transcript_segment WHERE transcriptId = ? ORDER BY idx", (run,)):
        units = text.encode("utf-16-le")  # the stored offsets count UTF-16 units
        for a, b, start, end in struct.iter_unpack("<4i", packed):
            words.append((units[2 * a:2 * b].decode("utf-16-le"), start, end))
            who.append(speaker)
    return words, who


class Part:
    """One answer: its words in the time of the recording as `PartWords` has them, how many belong to samples, and the seam before it."""

    def __init__(self, con, run, spans, key, stitch):
        gz, = con.execute("SELECT r.responseGz FROM provider_request r JOIN transcript t ON t.id = ? AND r.deviceId = t.deviceId"
                          " WHERE r.payloadKey = ? AND r.state = 'DONE'", (run, key)).fetchone()
        spans = json.loads(spans)
        ends, at = [], 0
        for s in spans:
            at += s["srcEndMs"] - s["srcStartMs"]
            ends.append(at)
        self.words, self.samples = [], 0
        for w in (w for u in json.loads(gzip.decompress(gz))["results"]["utterances"] for w in u["words"]):
            start = max(0, math.floor(w["start"] * 1000 + 0.5))
            end = max(start, math.floor(w["end"] * 1000 + 0.5))
            middle = (start + end) // 2
            n = next((n for n, e in enumerate(ends) if middle < e), len(ends) - 1)
            if spans[n]["role"] == "SAMPLE":
                self.samples = len(self.words) + 1
            moved = min(spans[n]["srcEndMs"], spans[n]["srcEndMs"] - ends[n] + middle) - middle
            text = w["word"] if w.get("punctuated_word") is None else w["punctuated_word"]
            self.words.append((text, max(0, start + moved), max(0, end + moved)))
        self.seam = json.loads(stitch)["seam"]


def parts_of(con, run):
    return [Part(con, run, *row) for row in
            con.execute("SELECT spans, payloadKey, stitch FROM transcript_chunk WHERE transcriptId = ? ORDER BY idx", (run,)).fetchall()]


def cuts(con, run):
    seams = [json.loads(s)["seam"] for s, in con.execute("SELECT stitch FROM transcript_chunk WHERE transcriptId = ? ORDER BY idx", (run,))]
    return [s and (s["prevEnd"], s["nextStart"], s["atMs"]) for s in seams]


def letters(text):
    return "".join(c for c in unicodedata.normalize("NFC", text).lower() if unicodedata.category(c)[0] in "LM" or unicodedata.category(c) == "Nd")


def apart(a, b):
    """The distance of two midpoints."""
    return abs(a[1] + a[2] - b[1] - b[2]) / 2


def compare(con):
    old, new = both_runs(con)
    (before, who_before), (after, who_after) = spoken(con, old), spoken(con, new)
    blocks = SequenceMatcher(None, before, after, autojunk=False).get_matching_blocks()
    same = [(b.a + i, b.b + i) for b in blocks for i in range(b.size)]
    kept = {j for _, j in same}
    added = Counter(w for j, w in enumerate(after) if j not in kept)

    voices, voices_back = defaultdict(set), defaultdict(set)
    for i, j in same:
        voices[who_before[i]].add(who_after[j])
        voices_back[who_after[j]].add(who_before[i])

    parts = parts_of(con, new)
    doubled = same_sound = 0
    seams = []
    for n in range(1, len(parts)):
        earlier, later = parts[n - 1], parts[n]
        end, start = later.seam["prevEnd"], later.seam["nextStart"]

        def came_in(hidden):
            """Those of the words that the cut hides that are in the lines now."""
            got = []
            for w in hidden:
                if added[w] > 0:
                    added[w] -= 1
                    got.append(w)
            return got

        from_later, from_earlier = came_in(later.words[later.samples:start]), came_in(earlier.words[end:])
        shown_earlier = earlier.words[earlier.seam["nextStart"] if earlier.seam else earlier.samples:end]
        shown_later = later.words[start:parts[n + 1].seam["prevEnd"] if n + 1 < len(parts) else None]
        for mine, heard, shown, shown_too in ((from_later, later, shown_earlier, from_earlier), (from_earlier, earlier, shown_later, from_later)):
            for w in mine:
                doubled += any(apart(s, w) <= TWICE_MS and letters(s[0]) == letters(w[0]) for s in shown + shown_too)
                same_sound += any(apart(s, w) <= NEAR_MS and not any(apart(s, o) <= PARTNER_MS for o in heard.words[heard.samples:]) for s in shown)
        if from_later or from_earlier:
            seams.append(f"seam_{n}: from_later={len(from_later)} from_earlier={len(from_earlier)}")

    one_to_one = all(len(v) == 1 for v in (*voices.values(), *voices_back.values()))
    return [
        f"seams: {len(parts) - 1}",
        f"seams_cut_elsewhere: {sum(a != b for a, b in zip(cuts(con, old), cuts(con, new), strict=True))}",
        f"words_before: {len(before)}", f"words_after: {len(after)}",
        f"lost: {len(before) - len(same)}", f"added: {len(after) - len(same)}", f"doubled: {doubled}", f"same_sound: {same_sound}",
        f"order_kept: {'yes' if (Counter(before) & Counter(after)).total() == len(same) else 'no'}",
        f"voices_one_to_one: {'yes' if one_to_one else 'no'}", *seams,
    ]


def main(args):
    try:
        path, name = args
        if not re.fullmatch(r"[A-Za-z0-9-]+", name):
            raise ValueError
        with closing(sqlite3.connect(f"{Path(path).resolve().as_uri()}?mode=ro", uri=True)) as con:
            con.execute("BEGIN")
            lines = compare(con)
    except Refused as e:
        print(f"REFUSED {e}")
        return 2
    except Exception as e:  # its message could hold text, a path or an id
        print(f"ERROR {type(e).__name__}")
        return 1
    print("\n".join(f"PROOF {name}_{line}" for line in lines))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
