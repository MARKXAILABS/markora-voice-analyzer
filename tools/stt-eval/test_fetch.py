"""Offline self-check for fetch_public.py (C-10): synthetic rows, TSV, tar and WAV only; no network.
Runs under plain `python3 -I`. Prints `ok <name>` per test."""
import array
import ast
import contextlib
import hashlib
import importlib.util
import io
import json
import re
import shutil
import sys
import tarfile
import tempfile
import urllib.error
import urllib.parse
import urllib.request
import wave
from pathlib import Path


def _no_network(*a, **k):
    raise AssertionError("network access attempted")


urllib.request.urlopen = _no_network
sys.dont_write_bytecode = True

HERE = Path(__file__).resolve().parent
FETCH = HERE / "fetch_public.py"
MANIFEST = HERE / "public-manifest.json"
_spec = importlib.util.spec_from_file_location("fetch_public", FETCH)
fp = importlib.util.module_from_spec(_spec)
try:
    _spec.loader.exec_module(fp)
except FileNotFoundError:  # reported per test below, so a missing module is 22 FAIL lines, not one traceback
    fp = None
SR = 16000


def ok(name):
    print(f"ok {name}")


def wav_bytes(samples):
    b = io.BytesIO()
    with wave.open(b, "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(array.array("h", samples).tobytes())
    return b.getvalue()


def tone(n, v=1000):
    return wav_bytes([v] * n)


def read_frames(path):
    with wave.open(str(path), "rb") as w:
        return array.array("h", w.readframes(w.getnframes()))


def passthrough(src, dst):
    shutil.copyfile(src, dst)


def expect_fail(code, fn, *a):
    try:
        fn(*a)
    except fp.Fail as e:
        assert e.code == code, (e.code, str(e))
        return str(e)
    raise AssertionError(f"expected exit {code}")


# ---------------------------------------------------------------- converter rules

def seg(start, end, spk, text):
    return {"start_time": start, "end_time": end, "speaker_id": spk, "transcript": text}


def test_diarbench_gloss():
    lines = fp.diarbench_lines([seg(0, 1, "Speaker 1", "एग्ज़ैक्टली(exactly) मार्केट (market) है")])
    assert lines == ["S1: exactly market है"], lines
    ok("diarbench_gloss")


def test_diarbench_number_gloss():
    assert fp.diarbench_lines([seg(0, 1, "A", "एक (1) बजे")]) == ["S1: 1 बजे"]
    ok("diarbench_number_gloss")


def test_tags_fillers_stripped():
    lines = fp.diarbench_lines([seg(0, 1, "A", "[Vocalization] हम्म अ हम [stutters] चलते हैं। um ok"),
                                seg(1, 2, "B", "हम्म [Vocalization] अ")])
    assert lines == ["S1: हम चलते हैं ok"], lines
    ok("tags_fillers_stripped")


def test_speakers_first_appearance():
    lines = fp.diarbench_lines([seg(9, 10, "spk_7", "four"), seg(0, 1, "spk_7", "one"),
                                seg(5, 6, "spk_7", "three"), seg(2, 3, "spk_2", "two")])
    assert lines == ["S1: one", "S2: two", "S1: three four"], lines
    ok("speakers_first_appearance")


def test_diarbench_cut():
    segs = [seg(0, 4, "A", "one"), seg(9.5, 9.9, "B", "two"), seg(10.0, 12, "A", "three")]
    assert fp.diarbench_lines(segs, end_s=10.0) == ["S1: one", "S2: two"]
    expect_fail(3, fp.diarbench_lines, segs + [seg(9.8, 10.5, "B", "late")], 10.0)
    ok("diarbench_cut")


def mucs_row(i, rec, text, spk="103085"):
    return {"segment_id": f"{spk}_{rec}_{i:04d}", "segment_part": f"{i:04d}", "speaker_id": spk, "transcript": text}


def test_mucs_codemix():
    rows = [mucs_row(1, "recA", "इसमें document formatting"), mucs_row(0, "recA", "नमस्ते spoken tutorial"),
            mucs_row(2, "recA", "impress window खोलें"), mucs_row(0, "recB", "other recording")]
    dur = {r["segment_id"]: 100 for r in rows}
    taken = fp.mucs_take(rows, lambda r: dur[r["segment_id"]], min_s=290, floor_s=240)
    assert [r["segment_part"] for r in taken] == ["0001", "0000", "0002"]
    assert fp.mucs_lines(taken) == ["S1: नमस्ते spoken tutorial इसमें document formatting impress window खोलें"]
    short = {k: 70 for k in dur}
    expect_fail(3, fp.mucs_take, rows, lambda r: short[r["segment_id"]], 290, 240)
    assert len(fp.mucs_take(rows, lambda r: 150, 290, 240)) == 2  # stops once >= 290 s
    ok("mucs_codemix")


def ami_row(mtg, b, e, spk, text):
    return {"meeting_id": mtg, "begin_time": b, "end_time": e, "speaker_id": spk, "text": text, "audio_id": f"{mtg}_{spk}_{b}"}


def test_ami_time_order():
    rows = [ami_row("EN2002a", 70, 72, "FEE005", "AND UM THEN"), ami_row("EN2002a", 61, 63, "MEE006", "SO WE START"),
            ami_row("EN2002a", 50, 62, "FEE005", "TOO EARLY"), ami_row("EN2002a", 350, 361, "MEE006", "TOO LATE"),
            ami_row("EN2002a", 65, 66, "MEE006", "RIGHT"), ami_row("IS1009b", 80, 81, "X", "OTHER MEETING"),
            ami_row("EN2002a", 90, 91, "FEE005", "UH"), ami_row("EN2002a", 75, 95, "MEE006", "LONG ONE"),
            ami_row("EN2002a", 80, 81, "FEE005", "SHORT")]
    lines, taken = fp.ami_lines(rows, "EN2002a", 60, 360)
    assert lines == ["S1: so we start right", "S2: and then", "S1: long one", "S2: short"], lines
    assert [r["begin_time"] for r in taken] == [61, 65, 70, 75, 80, 90]
    ok("ami_time_order")


TSV = ("1001\t11.wav\tLe chat, dort!\tle chat dort\tl e|c h a t\t32000\tMALE\n"
       "1002\t12.wav\tIl pleut.\til pleut\ti l|p l e u t\t16000\tFEMALE\n"
       "1003\t13.wav\tTrois\ttrois\tt r o i s\t16000\tMALE\n").encode()


def test_fleurs_transcription_verbatim():
    assert fp.fleurs_line(TSV, ["12.wav", "11.wav"]) == "S1: il pleut le chat dort"
    tsv = TSV.replace(b"le chat dort", "Le Chat, dört!".encode())
    assert fp.fleurs_line(tsv, ["11.wav", "12.wav"]) == "S1: Le Chat, dört! il pleut"
    ok("fleurs_transcription_verbatim")


def tar_gz(members):
    """members: [(name, bytes | None for a symlink | 'dir')]"""
    b = io.BytesIO()
    with tarfile.open(fileobj=b, mode="w:gz") as tf:
        for name, data in members:
            ti = tarfile.TarInfo(name)
            if data is None:
                ti.type, ti.linkname = tarfile.SYMTYPE, "/etc/passwd"
                tf.addfile(ti)
            elif data == "dir":
                ti.type = tarfile.DIRTYPE
                tf.addfile(ti)
            else:
                ti.size = len(data)
                tf.addfile(ti, io.BytesIO(data))
    return b.getvalue()


def test_tar_member_guard():
    with tempfile.TemporaryDirectory() as d:
        b3, b4 = tone(10, 3), tone(10, 4)
        blob = tar_gz([("test/", "dir"), ("../evil.wav", tone(5)), ("/abs.wav", tone(5)), ("test/1.wav", None),
                       ("test/2.wav", b"\0" * (11 * 1024 * 1024)), ("test/x.wav", tone(5)),
                       ("test/9.wav", tone(5)), ("test/3.wav", b3), ("test/4.wav", b4)])
        listed = {"1.wav", "2.wav", "3.wav", "4.wav", "x.wav"}  # 9.wav is not in test.tsv
        before = set(Path(d).rglob("*"))
        with contextlib.chdir(d):
            got = fp.tar_members(io.BytesIO(blob), listed)
        assert got == [("test/3.wav", b3), ("test/4.wav", b4)], [n for n, _ in got]
        assert set(Path(d).rglob("*")) == before and not Path(d).parent.joinpath("evil.wav").exists()
        assert not Path("/abs.wav").exists()
        junk = tar_gz([(f"test/{i}.wav", tone(5)) for i in range(100, 120)] + [("test/3.wav", b3), ("test/4.wav", b4)])
        expect_fail(3, fp.tar_members, io.BytesIO(junk), {"3.wav", "4.wav"})  # valid pair only after member 20
    ok("tar_member_guard")


def test_join_with_silence():
    with tempfile.TemporaryDirectory() as d:
        a, b, out = Path(d, "a.wav"), Path(d, "b.wav"), Path(d, "o.wav")
        a.write_bytes(tone(300, 7))
        b.write_bytes(tone(500, 9))
        fp.join_wavs([a, b], out, gap_frames=SR)
        f = read_frames(out)
        assert len(f) == 300 + SR + 500 and set(f[300:300 + SR]) == {0} and f[0] == 7 and f[-1] == 9
        with wave.open(str(out), "rb") as w:
            assert (w.getnchannels(), w.getsampwidth(), w.getframerate()) == (1, 2, SR)
    ok("join_with_silence")


def test_refs_lock_written_once():
    with tempfile.TemporaryDirectory() as d:
        Path(d, "refs").mkdir()
        Path(d, "coverage").mkdir()
        texts = {"refs/B.txt": "S1: b\n", "coverage/Z.txt": "S1: z\n", "refs/A.txt": "S1: a\n"}
        assert fp.write_lock(Path(d), texts) == "written"
        lines = Path(d, "refs.lock").read_text().splitlines()
        assert [ln.split("  ")[1] for ln in lines] == ["coverage/Z.txt", "refs/A.txt", "refs/B.txt"]
        assert lines[1] == hashlib.sha256(b"S1: a\n").hexdigest() + "  refs/A.txt"
        assert Path(d, "refs/A.txt").read_bytes() == b"S1: a\n"
        assert fp.write_lock(Path(d), texts) == "verified"
        old = Path(d, "refs.lock").read_bytes()
        expect_fail(3, fp.write_lock, Path(d), dict(texts, **{"refs/A.txt": "S1: changed\n"}))
        assert Path(d, "refs.lock").read_bytes() == old
        assert Path(d, "refs/A.txt").read_bytes() == b"S1: a\n"  # WR-10: the frozen reference survives
    ok("refs_lock_written_once")


# ---------------------------------------------------------------- synthetic end-to-end runs

DS_HOST = "https://datasets-server.huggingface.co"
SIGNED = "https://datasets-server.huggingface.co/cached-assets/x/{n}.wav?Expires=1&Signature=abc&X-Amz-Date=1"


def rows_url(ds, cfg, off, length=1):
    q = urllib.parse.urlencode({"dataset": ds, "config": cfg, "split": "test", "offset": off, "length": length})
    return f"{DS_HOST}/rows?{q}"


class Server:
    """Fake opener: routes = {url: bytes | callable() -> bytes | int status}; records every URL."""

    def __init__(self, routes):
        self.routes, self.calls = routes, []

    def __call__(self, req, timeout=None):
        url = req.full_url if hasattr(req, "full_url") else req
        self.calls.append(url)
        r = self.routes.get(url)
        if callable(r):
            r = r()
        if r is None:
            raise AssertionError(f"unexpected URL {url}")
        if isinstance(r, int):
            raise urllib.error.HTTPError(url, r, "err", {}, io.BytesIO(b""))
        return io.BytesIO(r)


def raiser(req, timeout=None):
    raise AssertionError("no request expected")


def diar_row(idx, segs, audio_n, nspk=2, dur=1.0):
    return {"row_idx": idx, "row": {"recording_id": f"rec_{idx}", "annotated_transcript": segs, "num_speakers": nspk,
                                    "duration_seconds": dur, "audio": [{"src": SIGNED.format(n=audio_n), "type": "audio/wav"}]}}


def page(*rows):
    return json.dumps({"rows": list(rows)}, ensure_ascii=False).encode()


def item(id_, role, dataset, urls, select, expect=None, **kw):
    parts = {"text": {"sha256": None}, "audio": {"sha256": None}}
    if dataset == "edinburghcstr/ami":
        parts["audio_reconstructed"] = {"sha256": None}
    return {"id": id_, "role": role, "dataset": dataset, "licence": "CC-BY-4.0", "attribution": "synthetic",
            "urls": urls, "select": select, "expect": expect or {}, **kw, "parts": parts}


AMI_MIRROR = "https://groups.inf.ed.ac.uk/ami/AMICorpusMirror/amicorpus/EN2002a/audio/EN2002a.Mix-Headset.wav"


def world():
    """Manifest + routes for a small synthetic set: DiarBench clip, 3-row long, AMI, FLEURS and MUCS."""
    R, A = {}, {}
    hi = rows_url("sarvamai/indic-diarbench", "Hindi", 82)
    R[hi] = page(diar_row(82, [seg(0, 0.4, "Speaker 1", "मेरा फ़ोन(phone)"), seg(0.5, 0.9, "Speaker 2", "हाँ जी")], 1))
    A[1] = tone(SR, 11)
    longs = []
    for k, off in enumerate((73, 74, 77)):
        u = rows_url("sarvamai/indic-diarbench", "Hindi", off)
        longs.append(u)
        R[u] = page(diar_row(off, [seg(0, 0.5, "Speaker 1", f"part {k}")], 10 + k, nspk=1, dur=0.5))
        A[10 + k] = tone(SR // 2, 20 + k)
    ami_page = rows_url("edinburghcstr/ami", "ihm", 0, 100)
    ami_rows = [{"row_idx": i, "row": {**ami_row("EN2002a", b, e, s, t), "audio": [{"src": SIGNED.format(n=30 + i)}],
                                       "microphone_id": "H0"}}
                for i, (b, e, s, t) in enumerate([(1.0, 1.5, "A", "HELLO THERE"), (1.25, 1.75, "B", "HI"),
                                                  (0.5, 1.2, "A", "EARLY"), (2.0, 3.5, "B", "LATE")])]
    R[ami_page] = json.dumps({"rows": ami_rows}).encode()
    for i, (b, e, *_r) in enumerate([(1.0, 1.5), (1.25, 1.75), (0.5, 1.2), (2.0, 3.5)]):
        A[30 + i] = tone(int((e - b) * SR), 20000)
    R[AMI_MIRROR] = 503
    tsv = "https://huggingface.co/datasets/google/fleurs/resolve/main/data/fr_fr/test.tsv"
    tar = "https://huggingface.co/datasets/google/fleurs/resolve/main/data/fr_fr/audio/test.tar.gz"
    R[tsv] = TSV
    R[tar] = tar_gz([("test/", "dir"), ("test/11.wav", tone(SR // 4, 5)), ("test/12.wav", tone(SR // 4, 6)),
                     ("test/13.wav", tone(SR // 4, 7))])
    mucs = rows_url("dianavdavidson/MUCS-Hinglish", "default", 5, 100)
    mrows = [{"row_idx": 5 + i, "row": {**mucs_row(i, "recA" if i < 3 else "recB", f"खंड {i} part"),
                                         "audio": [{"src": SIGNED.format(n=40 + i)}]}} for i in range(4)]
    R[mucs] = json.dumps({"rows": mrows}, ensure_ascii=False).encode()
    for i in range(4):
        A[40 + i] = tone(SR, 3)
    for n, b in A.items():
        R[SIGNED.format(n=n)] = b
    m = {"version": 1, "deepgram_languages": {"source": "https://developers.deepgram.com/docs/models-languages-overview.md",
                                              "pinned_utc": "2026-12-02T00:00:00Z", "base": ["ab", "fr"], "multi": ["en"]},
         "items": [item("HI-1", "clip", "sarvamai/indic-diarbench", [hi], {"config": "Hindi", "rows": [82], "end_s": 0.95},
                        {"num_speakers": [2], "duration_seconds": [1.0]}, **{"class": "hinglish", "speakers": 2}),
                   item("LONG", "long", "sarvamai/indic-diarbench", longs, {"config": "Hindi", "rows": [73, 74, 77]},
                        {"num_speakers": [1, 1, 1], "duration_seconds": [0.5, 0.5, 0.5]}),
                   item("EN-1", "clip", "edinburghcstr/ami", [ami_page, AMI_MIRROR],
                        {"meeting": "EN2002a", "offset": 0, "length": 4, "start_s": 1, "end_s": 3},
                        **{"class": "en", "speakers": 2}),
                   item("COV-fr", "coverage", "google/fleurs", [tsv, tar], {"config": "fr_fr", "members": None}, lang="fr"),
                   item("HE-5", "clip", "dianavdavidson/MUCS-Hinglish", [mucs], {"offset": 5, "min_s": 2, "floor_s": 2},
                        **{"class": "hinglish", "speakers": 1})]}
    return m, R


def run_fetch(golden, manifest, opener):
    o, e = io.StringIO(), io.StringIO()
    saved = fp.OPENER, fp.CONVERT, fp.SLEEP
    fp.OPENER, fp.CONVERT, fp.SLEEP = opener, passthrough, (lambda s: None)
    try:
        with contextlib.redirect_stdout(o), contextlib.redirect_stderr(e):
            code = fp.main(["--golden", str(golden), "--manifest", str(manifest)])
    finally:
        fp.OPENER, fp.CONVERT, fp.SLEEP = saved
    return code, o.getvalue(), e.getvalue()


def setup(d, m=None, routes=None):
    m0, r0 = world()
    mp = Path(d, "manifest.json")
    mp.write_text(json.dumps(m or m0, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    return mp, Server(routes or r0), Path(d, "golden")


def manifest_item(mp, id_):
    return next(i for i in json.loads(mp.read_text())["items"] if i["id"] == id_)


def test_ami_fallback_mix():
    with tempfile.TemporaryDirectory() as d:
        mp, srv, g = setup(d)
        code, out, err = run_fetch(g, mp, srv)
        assert code == 0, (out, err)
        assert srv.calls.count(AMI_MIRROR) == 3
        assert "AMI-FALLBACK EN2002a: reconstructed from 2 utterances" in out.splitlines(), out
        it = manifest_item(mp, "EN-1")
        assert it["parts"]["audio"]["sha256"] is None and re.fullmatch(r"[0-9a-f]{64}", it["parts"]["audio_reconstructed"]["sha256"])
        f = read_frames(g / "audio/EN-1.wav")
        assert len(f) == 2 * SR
        assert f[0] == 20000 and f[int(0.3 * SR)] == 32767 and f[int(0.6 * SR)] == 20000 and f[int(0.8 * SR)] == 0
        assert set(f[int(0.75 * SR):]) == {0}
        assert (g / "refs/EN-1.txt").read_text(encoding="utf-8") == "S1: hello there\nS2: hi\n"
    ok("ami_fallback_mix")


def test_no_signed_url_printed():
    with tempfile.TemporaryDirectory() as d:
        mp, srv, g = setup(d)
        code, out, err = run_fetch(g, mp, srv)
        text = out + err
        assert code == 0, text
        for bad in ("Signature=", "X-Amz-", "Expires=", "cached-assets", "/Users/", str(g), d, "मेरा", "hello", "part 0"):
            assert bad not in text, bad
        lines = out.splitlines()
        assert lines[-1].startswith("FETCH-SUMMARY items=5 clips=3 coverage=1 untested=1 downloaded_mb=1 ami_fallback=1"), lines[-1]
        allowed = re.compile(r"^(ITEM \S+ \S+ \S+ audio_s=\S+ sha256=[0-9a-f]{64} route=(direct|reconstructed) "
                             r"fetch=(downloaded|reused)|AMI-FALLBACK \S+: reconstructed from \d+ utterances|"
                             r"REFS-LOCK (written|verified) \d+|FETCH-SUMMARY .*)$")
        assert all(allowed.match(ln) for ln in lines), [ln for ln in lines if not allowed.match(ln)]
        gj = json.loads((g / "golden.json").read_text(encoding="utf-8"))
        assert gj["basis"] == "public-set" and gj["convention"] == "codemix-v1"
        assert [c["id"] for c in gj["clips"]] == ["HI-1", "EN-1", "HE-5"] and gj["long"]["file"] == "audio/LONG.wav"
        assert gj["coverage"]["untested"] == ["ab"] and gj["coverage"]["items"][0]["metric"] == "wer"
        assert gj["coverage"]["items"][0]["multi"] is False  # fr is not in the synthetic multi list
        assert len(read_frames(g / "audio/HI-1.wav")) == int(0.95 * SR)  # audio cut at end_s
        expect_fail(3, fp.http, "http://datasets-server.huggingface.co/rows?x=1")  # derived URLs must be https
        assert (g / "SOURCES.md").is_file() and oct((g / "raw").stat().st_mode & 0o777) == "0o700"
        assert (g / "refs/HI-1.txt").read_text(encoding="utf-8") == "S1: मेरा phone\nS2: हाँ जी\n"
        assert (g / "refs/HE-5.txt").read_text(encoding="utf-8") == "S1: खंड 0 part खंड 1 part\n"
        assert (g / "coverage/COV-fr.txt").read_text(encoding="utf-8") == "S1: le chat dort il pleut\n"
        assert len(read_frames(g / "audio/LONG.wav")) == 3 * (SR // 2)
        assert len(read_frames(g / "coverage/COV-fr.wav")) == SR // 4 + SR + SR // 4
        assert all(re.fullmatch(r"[A-Za-z0-9_-]+\.(text|audio|audio_reconstructed)\.\d+", p.name)
                   for p in (g / "raw").iterdir() if p.is_file())
    ok("no_signed_url_printed")


def test_tofu_record_then_refuse():
    with tempfile.TemporaryDirectory() as d:
        mp, srv, g = setup(d)
        assert run_fetch(g, mp, srv)[0] == 0
        m = json.loads(mp.read_text())
        assert all(p["sha256"] for i in m["items"] for k, p in i["parts"].items() if k != "audio" or i["id"] != "EN-1")
        assert mp.read_text() == json.dumps(m, indent=2, ensure_ascii=False) + "\n"
        code, out, _ = run_fetch(g, mp, raiser)
        assert code == 0 and "downloaded_mb=0" in out.splitlines()[-1], out
        m0, routes = world()
        sig = SIGNED.format(n=1)
        routes[sig] = tone(SR, 99)
        g2 = Path(d, "golden2")
        code, out, err = run_fetch(g2, mp, Server(routes))
        assert code == 3 and "HI-1" in err, (code, err)
        assert not (g2 / "audio/HI-1.wav").exists() and not (g2 / "refs/HI-1.txt").exists()
    ok("tofu_record_then_refuse")


def one_item(it, routes):
    m, _ = world()
    m["items"] = [it]
    return m, routes


def test_converter_change_leaves_frozen_refs():
    """WR-10: a re-run whose converter output differs fails before overwriting the locked references."""
    with tempfile.TemporaryDirectory() as d:
        m, R = world()
        m["items"] = m["items"][:1]
        mp, srv, g = setup(d, m, R)
        assert run_fetch(g, mp, srv)[0] == 0
        frozen = (g / "refs/HI-1.txt").read_bytes()
        lock = (g / "refs.lock").read_bytes()
        saved = fp.clean
        fp.clean = lambda t: saved(t) + " changed"
        try:
            code, _, err = run_fetch(g, mp, raiser)
        finally:
            fp.clean = saved
        assert code == 3 and "refs.lock differs" in err, (code, err)
        assert (g / "refs/HI-1.txt").read_bytes() == frozen and (g / "refs.lock").read_bytes() == lock
    ok("converter_change_leaves_frozen_refs")


def test_route_single_file():
    with tempfile.TemporaryDirectory() as d:
        m, R = world()
        m["items"] = m["items"][:1]
        mp, srv, g = setup(d, m, R)
        assert run_fetch(g, mp, srv)[0] == 0
        assert (g / "raw/HI-1.audio.0").read_bytes() == R[SIGNED.format(n=1)]
        assert manifest_item(mp, "HI-1")["parts"]["audio"]["sha256"] == hashlib.sha256(R[SIGNED.format(n=1)]).hexdigest()
        code, out, _ = run_fetch(g, mp, raiser)
        assert code == 0 and "route=direct fetch=reused" in out and out.splitlines()[-1].endswith("downloaded_mb=0 ami_fallback=0"), out
        m["items"][0]["expect"]["num_speakers"] = [3]
        mp.write_text(json.dumps(m, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
        srv2, g2 = Server(R), Path(d, "golden2")
        code, _, err = run_fetch(g2, mp, srv2)
        assert code == 3 and "HI-1" in err and SIGNED.format(n=1) not in srv2.calls, (code, err)
        assert not (g2 / "audio/HI-1.wav").exists()
    ok("route_single_file")


def test_route_multipart_long():
    with tempfile.TemporaryDirectory() as d:
        m, R = world()
        m["items"] = [m["items"][1]]
        mp, srv, g = setup(d, m, R)
        assert run_fetch(g, mp, srv)[0] == 0
        b = [R[SIGNED.format(n=10 + k)] for k in range(3)]
        assert [(g / f"raw/LONG.audio.{k}").read_bytes() for k in range(3)] == b
        assert manifest_item(mp, "LONG")["parts"]["audio"]["sha256"] == hashlib.sha256(b"".join(b)).hexdigest()
        (g / "raw/LONG.audio.1").write_bytes(b"tampered")
        srv2 = Server(R)
        code, out, err = run_fetch(g, mp, srv2)
        assert code == 0 and (g / "raw/LONG.audio.1").read_bytes() == b[1] and SIGNED.format(n=11) in srv2.calls, (out, err)
        (g / "raw/LONG.audio.1").write_bytes(b"tampered")
        (g / "audio/LONG.wav").unlink()
        R2 = dict(R)
        R2[SIGNED.format(n=11)] = tone(SR // 2, 77)
        code, out, err = run_fetch(g, mp, Server(R2))
        assert code == 3 and "LONG" in err and not (g / "audio/LONG.wav").exists(), (code, err)
    ok("route_multipart_long")


def test_route_ami_reconstruction_pinned():
    with tempfile.TemporaryDirectory() as d:
        m, R = world()
        m["items"] = [m["items"][2]]
        mp, srv, g = setup(d, m, R)
        assert run_fetch(g, mp, srv)[0] == 0
        R2 = dict(R)
        R2[AMI_MIRROR] = tone(4 * SR)
        srv2 = Server(R2)
        code, out, _ = run_fetch(g, mp, srv2)
        lines = out.splitlines()
        assert code == 0 and not srv2.calls, srv2.calls
        assert any("route=reconstructed fetch=reused" in ln for ln in lines)
        assert "AMI-FALLBACK EN2002a: reconstructed from 2 utterances" in lines
        assert lines[-1].endswith("downloaded_mb=0 ami_fallback=1"), lines[-1]
        (g / "raw/EN-1.audio_reconstructed.1").unlink()
        srv3 = Server(R2)
        code, out, err = run_fetch(g, mp, srv3)
        assert code == 0 and AMI_MIRROR not in srv3.calls and srv3.calls, (srv3.calls, err)
        assert (g / "raw/EN-1.audio_reconstructed.1").is_file()
        it = manifest_item(mp, "EN-1")
        it["parts"]["audio"]["sha256"] = it["parts"]["audio_reconstructed"]["sha256"]
        m2 = json.loads(mp.read_text())
        m2["items"] = [it]
        mp.write_text(json.dumps(m2, indent=2) + "\n")
        code, _, err = run_fetch(g, mp, raiser)
        assert code == 3 and "EN-1" in err, err  # both audio routes filled
        it["parts"]["audio_reconstructed"]["sha256"] = None
        m2["items"] = [it]
        mp.write_text(json.dumps(m2, indent=2) + "\n")
        srv4 = Server(R)  # mirror answers 503
        code, _, err = run_fetch(Path(d, "golden4"), mp, srv4)
        assert code == 1 and srv4.calls.count(AMI_MIRROR) == 3, (code, err)
        assert not any("cached-assets" in c for c in srv4.calls)  # never reconstructs
    ok("route_ami_reconstruction_pinned")


def test_route_fleurs_member():
    with tempfile.TemporaryDirectory() as d:
        m, R = world()
        m["items"] = [m["items"][3]]
        tar = m["items"][0]["urls"][1]
        b3, b4 = tone(SR // 4, 8), tone(SR // 4, 9)
        R[tar] = tar_gz([("test/", "dir"), ("test/7.wav", tone(5)), ("test/13.wav", b3), ("test/11.wav", b4)])
        mp, srv, g = setup(d, m, R)
        code, out, err = run_fetch(g, mp, srv)
        assert code == 0, err
        it = manifest_item(mp, "COV-fr")
        assert it["parts"]["audio"]["sha256"] == hashlib.sha256(b3 + b4).hexdigest()
        assert it["parts"]["audio"]["sha256"] != hashlib.sha256(R[tar]).hexdigest()
        assert (g / "raw/COV-fr.audio.0").read_bytes() == b3 and (g / "raw/COV-fr.audio.1").read_bytes() == b4
        assert it["select"]["members"] == ["test/13.wav", "test/11.wav"]
        assert (g / "coverage/COV-fr.txt").read_text(encoding="utf-8") == "S1: trois le chat dort\n"
        code, out, _ = run_fetch(g, mp, raiser)
        assert code == 0 and out.splitlines()[-1].endswith("downloaded_mb=0 ami_fallback=0"), out
    ok("route_fleurs_member")


# ---------------------------------------------------------------- committed manifest and source checks

HOSTS = {"huggingface.co", "datasets-server.huggingface.co", "groups.inf.ed.ac.uk", "developers.deepgram.com"}


def test_manifest_public_only():
    text = MANIFEST.read_text(encoding="utf-8")
    m = json.loads(text)
    urls = [m["deepgram_languages"]["source"]] + [u for i in m["items"] for u in i["urls"]]
    for u in urls:
        p = urllib.parse.urlparse(u)
        assert p.scheme == "https" and p.hostname in HOSTS, u
    assert all(i.get("licence") and i.get("attribution") for i in m["items"])
    for bad in ("/Users/", "@", "token", "Signature"):
        assert bad not in text, bad
    ok("manifest_public_only")


def test_stdlib_only():
    tree = ast.parse(FETCH.read_text(encoding="utf-8"))
    mods = {a.name.split(".")[0] for n in ast.walk(tree) if isinstance(n, ast.Import) for a in n.names}
    mods |= {n.module.split(".")[0] for n in ast.walk(tree) if isinstance(n, ast.ImportFrom) and n.module}
    assert mods and mods <= set(sys.stdlib_module_names), mods - set(sys.stdlib_module_names)
    calls = [n for n in ast.walk(tree) if isinstance(n, ast.keyword) and n.arg == "shell"]
    assert not calls and "os.system" not in FETCH.read_text() and "popen" not in FETCH.read_text().lower()
    ok("stdlib_only")


def test_coverage_untested():
    m = {"deepgram_languages": {"base": ["ab", "fr", "ja", "zh", "brx"], "multi": ["fr", "ja", "zh-HK"]}}
    assert fp.untested(m, ["fr", "ja", "zh-HK"]) == ["ab", "brx"]
    assert [fp.metric(x) for x in ("ja", "zh-HK", "fr", "th", "my")] == ["cer", "cer", "wer", "cer", "cer"]
    real = json.loads(MANIFEST.read_text(encoding="utf-8"))
    covered = [i["lang"] for i in real["items"] if i["role"] == "coverage"]
    assert len(fp.untested(real, covered)) == 19, fp.untested(real, covered)
    ok("coverage_untested")


def test_manifest_hash_lines():
    text = MANIFEST.read_text(encoding="utf-8")
    m = json.loads(text)
    assert text == json.dumps(m, indent=2, ensure_ascii=False) + "\n"
    for i in m["items"]:
        assert isinstance(i["parts"]["text"], dict) and set(i["parts"]["text"]) == {"sha256"}
        assert isinstance(i["parts"]["audio"], dict) and set(i["parts"]["audio"]) == {"sha256"}
    for ln in text.splitlines():
        if re.search(r"[0-9a-f]{64}", ln):
            assert re.fullmatch(r'\s*"sha256": "[0-9a-f]{64}",?', ln), ln
    ok("manifest_hash_lines")


if __name__ == "__main__":
    failed = []
    for name, fn in list(globals().items()):
        if name.startswith("test_") and callable(fn):
            try:
                fn()
            except Exception as e:
                failed.append(name)
                print(f"FAIL {name[5:]}: {type(e).__name__}: {e}"[:400])
    sys.exit(1 if failed else 0)
