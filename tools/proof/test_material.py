"""Self-check for material.py: generated tones and a made-up archive only, nothing is downloaded. Needs ffmpeg. Prints `ok <name>` per
case and ends non-zero at the first failure."""
import array
import contextlib
import importlib.util
import io
import json
import math
import subprocess
import sys
import tempfile
from pathlib import Path

sys.dont_write_bytecode = True
HERE = Path(__file__).resolve().parent


def load(name):
    spec = importlib.util.spec_from_file_location(name, HERE / f"{name}.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


material = load("material")
pages = load("test_plaud_shape").pages  # reads Ogg with a checksum of its own

RATE = 16_000
HOUR = 3_000  # ms: the hours of these tests
FRAME_MS = 20


def no_net(*_, **__):
    raise AssertionError("a test asked the network")


material.OPEN = no_net


def sweep(out, seconds, low, high):
    """A tone that climbs from [low] to [high] Hz, so that each moment of it sounds different."""
    k = (high - low) / (2 * seconds)
    subprocess.run(["ffmpeg", "-v", "error", "-f", "lavfi", "-i", f"aevalsrc='0.5*sin(2*PI*({low}+{k}*t)*t)':s=16000:d={seconds}",
                    "-ac", "1", "-b:a", "64k", str(out)], check=True)


def said(act, *args, **kw):
    """What a command returned and everything it printed."""
    out = io.StringIO()
    with contextlib.redirect_stdout(out), contextlib.redirect_stderr(out):
        code = act(*args, **kw)
    return code, out.getvalue()


def sound(ogg):
    pcm = subprocess.run(["ffmpeg", "-v", "error", "-i", str(ogg), "-map", "0:a:0", "-ac", "1", "-ar", str(RATE), "-f", "s16le", "pipe:1"],
                         check=True, capture_output=True).stdout
    return array.array("h", pcm)


def hertz(pcm, at_ms):
    """How often the sound crosses zero upwards in the 200 ms from [at_ms] on."""
    part = pcm[at_ms * RATE // 1000:(at_ms + 200) * RATE // 1000]
    return 5 * sum(a < 0 <= b for a, b in zip(part, part[1:]))


def book(tmp):
    """Three files of 2.5 s: two hours and a rest. Their names are in the order of the book."""
    folder = tmp / "book"
    folder.mkdir()
    for i in range(3):
        sweep(folder / f"part_0{i + 1}_64kb.mp3", 2.5, 300 + 600 * i, 900 + 600 * i)
    return folder


def three(tmp):
    out = tmp / "three.ogg"
    book(tmp)
    with contextlib.chdir(tmp):  # relative names too
        code, text = said(material.build3h, Path("book"), Path("three.ogg"), hour_ms=HOUR)
    assert code == 0, text
    assert str(tmp) not in text, "a path is printed"
    return out, text


def layout_table_matches_the_file(tmp):
    out, text = three(tmp)
    rows = [r.split() for r in text.splitlines() if r.startswith("LAYOUT ")]
    assert (tmp / "three.layout").read_text().splitlines() == [" ".join(r) for r in rows], "the table beside the file is the printed one"
    assert [r[1] for r in rows] == ["hour1", "hour2", "hour1"]
    spans = [(int(r[2]), int(r[3])) for r in rows]
    assert spans == [(i * HOUR, (i + 1) * HOUR) for i in range(3)], spans
    length = max(p[1] for p in pages(out.read_bytes())) / 48
    assert abs(length - spans[-1][1]) <= FRAME_MS, f"{length} ms in the file"
    # Each row names what is there: the tone climbs by 240 Hz a second over the whole book, and so do the hours cut from it.
    pcm = sound(out)
    for (start, _), begin in zip(spans, (0, HOUR, 0)):
        for at in (300, 1_500, 2_600):
            t = begin + at
            want = 300 + 600 * (t // 2_500) + 240 * (t % 2_500 + 100) / 1000
            if 200 < t % 2_500 < 2_200:  # not at the joint of two files, where the MP3 encoder pads
                assert abs(hertz(pcm, start + at) - want) < 60, f"{start} + {at} ms: {hertz(pcm, start + at)} Hz, not {want}"


def hour_one_is_repeated(tmp):
    """The best fit of the third hour on the first one lies within one packet, and the second one fits nowhere."""
    pcm = sound(three(tmp)[0])
    each = RATE // 1000

    def fit(at_ms, by_ms, length_ms=400):
        a = pcm[at_ms * each:(at_ms + length_ms) * each]
        b = pcm[(at_ms + by_ms) * each:(at_ms + by_ms + length_ms) * each]
        return sum(x * y for x, y in zip(a, b)) / math.sqrt(sum(x * x for x in a) * sum(y * y for y in b) or 1)

    for at in (200, 1_300, 2_500):
        best = max(range(2 * HOUR - 60, 2 * HOUR + 61, 1), key=lambda by: fit(at, by))
        assert abs(best - 2 * HOUR) <= FRAME_MS and fit(at, best) > 0.9, f"{at} ms: shifted by {best - 2 * HOUR} ms, fit {fit(at, best):.2f}"
        assert max(fit(at, by) for by in range(HOUR - 60, HOUR + 61, 5)) < 0.5, "control: hour two is another one"


def file_has_plaud_shape(tmp):
    made = pages(three(tmp)[0].read_bytes())
    audio, data = made[0][2], made[1][2]
    assert audio != data and made[0][5][:8] == b"OpusHead" and made[1][5][:8] == b"PLAUD.AI"
    sent = [p for p in made[3:] if p[2] == audio]
    assert all(set(p[4]) == {80} for p in sent), "32 kbit/s in 20 ms packets"
    assert [len(p[4]) for p in sent[:-1]] == [18] * (len(sent) - 1), "18 packets to a page"
    assert [p[2] for p in made[3:]] == [audio, data] * len(sent)

    # A whole recording is never written over, and too short a book gives none.
    out = tmp / "short.ogg"
    code, text = said(material.build3h, tmp / "book", out, hour_ms=4_000)
    assert code != 0 and "FAIL" in text and str(tmp) not in text and not out.exists()
    before = (tmp / "three.ogg").read_bytes()
    assert said(material.build3h, tmp / "book", tmp / "three.ogg", hour_ms=HOUR)[0] != 0
    assert (tmp / "three.ogg").read_bytes() == before
    assert {p.name for p in tmp.iterdir()} == {"book", "three.ogg", "three.layout"}, "nothing is left behind"


class Archive:
    """The item as the archive describes it, and what it sends."""

    def __init__(self, files, sends=None):
        self.meta = {"files": [{"name": n, "format": f, "size": str(s)} for n, f, s in files]}
        self.sends = sends or {n: bytes([7]) * s for n, f, s in files}
        self.asked = []

    def open(self, url, timeout=None):
        assert url.startswith("https://archive.org/") and timeout, url
        self.asked.append(url)
        kind, item, *name = url.removeprefix("https://archive.org/").split("/", 2)
        assert item == "crimeandpunishment_1911_librivox"
        return io.BytesIO(json.dumps(self.meta).encode() if kind == "metadata" else self.sends[name[0]])


MP3 = "64Kbps MP3"
GOOD = [("cp_02_64kb.mp3", MP3, 900), ("cp_01_64kb.mp3", MP3, 500), ("cp_01.mp3", "128Kbps MP3", 999), ("cp_01.ogg", "Ogg Vorbis", 700)]


def fetch(tmp, archive, *wanted):
    material.OPEN = archive.open
    try:
        code, text = said(material.fetch, list(wanted), tmp / "item")
    finally:
        material.OPEN = no_net
    assert str(tmp) not in text, "a path is printed"
    return code, text, sorted(p.name for p in (tmp / "item").iterdir()) if (tmp / "item").exists() else []


def unexpected_name_refused(tmp):
    archive = Archive(GOOD)
    for wanted in ("cp_01.mp3", "cp_01.ogg", "cp_09_64kb.mp3", "../cp_01_64kb.mp3", "", "0", "3", "-1"):
        code, text, there = fetch(tmp, archive, wanted)
        assert code != 0 and "FAIL" in text and there == [], wanted
    assert all("/metadata/" in url for url in archive.asked), "nothing was asked for"

    # A name in the item's own list that would leave the folder, or be read as something else.
    for name in ("../up_64kb.mp3", "/abs_64kb.mp3", "a/b_64kb.mp3", ".hidden.mp3", "-i.mp3", "list.txt", "a\n.mp3", "a'b.mp3", "x.mp3?y"):
        code, _, there = fetch(tmp, Archive(GOOD + [(name, MP3, 5)]), "all")
        assert code != 0 and there == [] and not (tmp / "up_64kb.mp3").exists(), name

    # Control: by number in the order of the book, by name, and all; what is there already is not fetched again.
    assert fetch(tmp, archive, "1")[::2] == (0, ["cp_01_64kb.mp3"])
    assert (tmp / "item" / "cp_01_64kb.mp3").read_bytes() == bytes([7]) * 500
    archive.asked.clear()
    assert fetch(tmp, archive, "cp_02_64kb.mp3", "1")[::2] == (0, ["cp_01_64kb.mp3", "cp_02_64kb.mp3"])
    assert fetch(tmp, archive, "all")[0] == 0
    assert [u.rsplit("/", 1)[1] for u in archive.asked if "/download/" in u] == ["cp_02_64kb.mp3"]

    # A folder that holds anything else is not this tool's.
    (tmp / "item" / "json.py").write_text("raise SystemExit('run')\n")
    assert fetch(tmp, archive, "all")[0] != 0


def unexpected_size_refused(tmp):
    name = "cp_01_64kb.mp3"
    for sent in (b"", bytes(499), bytes(501), bytes(5_000_000)):
        code, text, there = fetch(tmp, Archive(GOOD, {name: sent}), name)
        assert code != 0 and "FAIL" in text and there == [], f"{len(sent)} bytes for 500"
    for size in (0, -5, 10 ** 9):  # one file of the item is about 15 MB
        archive = Archive([(name, MP3, size)], {name: b"x"})
        code, _, there = fetch(tmp, archive, name)
        assert code != 0 and there == [] and len(archive.asked) == 1, f"a listed size of {size} is refused before the download"
    # A file that was changed since it was fetched is not taken for the real one.
    assert fetch(tmp, Archive(GOOD), name)[0] == 0
    (tmp / "item" / name).write_bytes(bytes(3))
    assert fetch(tmp, Archive(GOOD), name)[0] != 0


def stays_on_https_at_the_archive(_):
    for url in ("http://archive.org/x", "https://example.org/x", "https://archive.org.example.org/x", "file:///etc/hosts", "https://notarchive.org/"):
        try:
            material.HttpsAtTheArchive().redirect_request(None, None, 302, "Found", {}, url)
        except material.Refused:
            continue
        raise AssertionError(url)
    from urllib.request import Request
    onward = material.HttpsAtTheArchive().redirect_request(Request("https://archive.org/a"), None, 302, "Found", {}, "https://ia800.us.archive.org/b")
    assert onward.full_url == "https://ia800.us.archive.org/b"


def a_list_is_not_a_recording(tmp):
    """A downloaded file is read as MP3 or not at all: ffmpeg would follow the names in a play list."""
    folder = tmp / "book"
    folder.mkdir()
    sweep(folder / "private.wav", 9, 300, 900)
    (folder / "a_64kb.mp3").write_text("ffconcat version 1.0\nfile private.wav\n")
    code, _ = said(material.build3h, folder, tmp / "out.ogg", hour_ms=HOUR)
    assert code != 0 and not (tmp / "out.ogg").exists()


def thirty_hours_add_up(tmp):
    """The plan of D-10, scaled down: the talk near both ends, the repeat cut to fit, the length exact."""
    talk = tmp / "talk.mp3"
    sweep(talk, 1, 2_500, 2_900)
    lines = []
    for i in range(6):
        lines.append(tmp / f"line{i}.wav")
        sweep(lines[-1], 0.15, 1_000, 1_100)
    out = tmp / "thirty.ogg"
    code, text = said(material.build30h, book(tmp), talk, lines, out, total_ms=15_000, hour_ms=1_000, quiet_ms=2_000)
    assert code == 0 and str(tmp) not in text, text
    rows = [(r.split()[1], *map(int, r.split()[2:])) for r in text.splitlines() if r.startswith("LAYOUT ")]
    pieces = [r for r in rows if r[0] != "quiet_line"]
    assert [r[0] for r in pieces] == ["book", "talk", "book", "book", "quiet", "talk", "book"], pieces
    assert pieces[0][1] == 0 and pieces[-1][2] == 15_000 and all(a[2] == b[1] for a, b in zip(pieces, pieces[1:])), pieces
    assert abs(max(p[1] for p in pages(out.read_bytes())) / 48 - 15_000) <= FRAME_MS
    first, again = pieces[:3:2], pieces[3::3]
    assert first[1][3] == first[0][2] and again[0][3] == 0 and again[1][3] == again[0][2] - again[0][1], "the book goes on where it stopped"
    quiet = next(r for r in pieces if r[0] == "quiet")
    spoken = [r for r in rows if r[0] == "quiet_line"]
    assert len(spoken) == 6 and all(quiet[1] < r[1] < r[2] < quiet[2] for r in spoken), spoken
    pcm = sound(out)

    def loud(a, b):
        part = pcm[a * 16:b * 16]
        return math.sqrt(sum(x * x for x in part) / len(part))

    for r in spoken:
        assert 2 * loud(r[1] - 60, r[1] - 10) < loud(r[1] + 20, r[2] - 20) < loud(200, 800) / 10, "over the room noise, and far under the talk"


# ---- The same plan, looked at line by line. An hour is 4 s here, and the sound is measured per second as in the real one.

def silent_in(out, seconds, low, high, from_s, to_s):
    """A climbing tone with silence from [from_s] to [to_s]."""
    k = (high - low) / (2 * seconds)
    subprocess.run(["ffmpeg", "-v", "error", "-f", "lavfi", "-i",
                    f"aevalsrc='0.5*sin(2*PI*({low}+{k}*t)*t)*(1-between(t,{from_s},{to_s}))':s=16000:d={seconds}", "-ac", "1", "-b:a", "64k", str(out)], check=True)


TALK_MS = 5_000


def thirty(tmp, total_ms=35_000, name="thirty.ogg"):
    """12 s of book with silence from 6 s to 9 s, and a talk of 5 s with silence from 2 s to 4 s."""
    if not (tmp / "book").exists():
        (tmp / "book").mkdir()
        sweep(tmp / "book" / "part_01_64kb.mp3", 6, 300, 900)
        silent_in(tmp / "book" / "part_02_64kb.mp3", 6, 1_000, 1_600, 0, 3)
        silent_in(tmp / "talk.wav", TALK_MS / 1000, 2_500, 2_900, 2, 4)
        for i in range(6):
            sweep(tmp / f"line{i}.wav", 0.15, 1_000, 1_100)
    out = tmp / name
    code, text = said(material.build30h, tmp / "book", tmp / "talk.wav", [tmp / f"line{i}.wav" for i in range(6)], out,
                      total_ms=total_ms, hour_ms=4_000, quiet_ms=3_000)
    assert str(tmp) not in text, "a path is printed"
    if code != 0:
        return None, text
    table = out.with_suffix(".layout").read_text().splitlines()
    return out, [(r.split()[1], *map(int, r.split()[2:])) for r in table if r.startswith("LAYOUT ")]


def conversation_near_both_ends(tmp):
    out, rows = thirty(tmp)
    talks = [r for r in rows if r[0] == "talk"]
    assert len(talks) == 2 and all(r[2] - r[1] == TALK_MS and r[3] == 0 for r in talks), talks
    assert talks[0][1] == 4_000 and talks[1][2] == 35_000 - 4_000, f"an hour from both ends: {talks}"
    pcm = sound(out)
    for r in talks:
        for at in (300, 1_500, 4_400):
            want = 2_500 + 400 * (at + 100) / TALK_MS
            assert abs(hertz(pcm, r[1] + at) - want) < 40, f"{at} ms into the talk: {hertz(pcm, r[1] + at)} Hz, not {want}"


def repeat_trimmed_to_the_total(tmp):
    for total in (35_000, 31_500):
        out, rows = thirty(tmp, total, f"t{total}.ogg")
        book = [r for r in rows if r[0] == "book"]
        first, again = book[:2], book[2:]
        assert sum(r[2] - r[1] for r in first) == 12_000, "the whole book once"
        assert sum(r[2] - r[1] for r in again) == total - 12_000 - 2 * TALK_MS - 3_000, f"the repeat fills what is left: {again}"
        assert again[0][3] == 0 and rows[-1][2] == total
        assert abs(max(p[1] for p in pages(out.read_bytes())) / 48 - total) <= FRAME_MS
    # Too little or too much is left for the repeat: no file, rather than one of another length.
    for total in (29_000, 42_000):
        assert thirty(tmp, total, "no.ogg")[0] is None and not (tmp / "no.ogg").exists() and not (tmp / "no.layout").exists(), total


def six_quiet_lines_in_the_table(tmp):
    out, rows = thirty(tmp)
    quiet = next(r for r in rows if r[0] == "quiet")
    lines = [r for r in rows if r[0] == "quiet_line"]
    assert len(lines) == 6 and all(quiet[1] < r[1] < r[2] < quiet[2] for r in lines), lines
    assert all(a[2] < b[1] for a, b in zip(lines, lines[1:])), "one after the other"
    pcm = sound(out)

    def level(a, b):
        part = pcm[a * 16:b * 16]
        return 20 * math.log10(math.sqrt(sum(x * x for x in part) / len(part)) / 32_768)

    for r in lines:
        assert -42 < level(r[1] + 20, r[2] - 20) < -36, f"a tone of -9 dB, 30 dB lower: {level(r[1] + 20, r[2] - 20):.1f}"


def speech_stretches_match_the_tones(tmp):
    """The silence of the book and of the talk is no speech, wherever a piece of them lies; nor is the quiet stretch, which has rows of its own."""
    out, rows = thirty(tmp)
    want = []
    for what, start, end, begin in rows:
        loud = {"book": [(0, 6_000), (9_000, 12_000)], "talk": [(0, 2_000), (4_000, 5_000)]}.get(what, [])
        for a, b in loud:
            a, b = max(a, begin) - begin + start, min(b, begin + end - start) - begin + start
            if a < b and want and want[-1][1] == a:
                want[-1][1] = b
            elif a < b:
                want.append([a, b])
    table = out.with_suffix(".layout").read_text().splitlines()
    got = [tuple(map(int, r.split()[1:])) for r in table if r.startswith("SPEECH ")]
    assert len(got) == len(want) > 3, f"{got}, not {want}"
    for g, w in zip(got, want):  # to the second: one that is partly loud counts as loud
        assert w[0] - 1_000 < g[0] <= w[0] + 50 and w[1] - 50 <= g[1] < w[1] + 1_000, f"{got}, not {want}"
    assert [r.split()[0] for r in table] == ["LAYOUT"] * len(rows) + ["SPEECH"] * len(got), "nothing else, and the pieces first"
    # A pause between two sentences is under the bar, and a voice from the next room over it.
    wav = tmp / "levels.wav"
    subprocess.run(["ffmpeg", "-v", "error", "-f", "lavfi", "-i", "aevalsrc='(0.0014*lt(t,2)+0.02*gte(t,2))*sin(2*PI*440*t)':s=16000:d=4", str(wav)], check=True)
    assert material.loud_seconds(wav) == [(2_000, 4_000)], material.loud_seconds(wav)


if __name__ == "__main__":
    for case in (layout_table_matches_the_file, hour_one_is_repeated, file_has_plaud_shape, unexpected_name_refused, unexpected_size_refused,
                 stays_on_https_at_the_archive, a_list_is_not_a_recording, thirty_hours_add_up, conversation_near_both_ends,
                 repeat_trimmed_to_the_total, six_quiet_lines_in_the_table, speech_stretches_match_the_tones):
        with tempfile.TemporaryDirectory() as d:
            case(Path(d).resolve())
        print(f"ok {case.__name__}", flush=True)
