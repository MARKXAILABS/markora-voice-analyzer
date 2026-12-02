"""Self-check for eval.py: synthetic data only, no network. Prints `ok <name>` per test."""
import ast
import contextlib
import hashlib
import importlib.util
import io
import json
import re
import subprocess
import sys
import tempfile
import urllib.error
import urllib.request
from fractions import Fraction
from pathlib import Path


def _no_network(*a, **k):
    raise AssertionError("network access attempted")


urllib.request.urlopen = _no_network  # nothing in these tests may reach the network
sys.dont_write_bytecode = True  # no __pycache__ next to the tools

EVAL = Path(__file__).with_name("eval.py")
_spec = importlib.util.spec_from_file_location("stt_eval", EVAL)
ev = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(ev)
F = Fraction
PP = F(1, 100)


def ok(name):
    print(f"ok {name}")


def run(argv):
    """main(argv) -> (exit code, stdout, stderr)."""
    o, e = io.StringIO(), io.StringIO()
    with contextlib.redirect_stdout(o), contextlib.redirect_stderr(e):
        code = ev.main(argv)
    return code, o.getvalue(), e.getvalue()


def response(pairs, lang=None, duration=300.0):
    """Deepgram-shaped response from [(word, speaker int)]."""
    words = [{"word": w.lower(), "punctuated_word": w, "speaker": s, "start": i, "end": i + 0.5}
             for i, (w, s) in enumerate(pairs)]
    ch = {"alternatives": [{"transcript": " ".join(w for w, _ in pairs), "words": words}]}
    if lang:
        ch["detected_language"] = lang
    utts, cur = [], None
    for w in words:
        if cur and cur["speaker"] == w["speaker"]:
            cur["transcript"] += " " + w["punctuated_word"]
            cur["end"] = w["end"]
        else:
            cur = {"speaker": w["speaker"], "start": w["start"], "end": w["end"], "transcript": w["punctuated_word"]}
            utts.append(cur)
    return {"metadata": {"duration": duration}, "results": {"channels": [ch], "utterances": utts}}


REF_EN = "S1: we should ship the release today\nS2: yes after the review\n"
REF_HG1 = "S1: मेरा phone नंबर है\nS2: कल meeting में बात करेंगे\n"
REF_HG2 = "S1: ऑफिस में आज बहुत काम है\nS2: ठीक है मैं laptop लाऊंगा\n"
HYP = {
    "EN1": [("We", 0), ("should", 0), ("ship", 0), ("the", 0), ("release", 0), ("today.", 0),
            ("Yes,", 1), ("after", 1), ("the", 1), ("review.", 1)],
    "HG1": [("मेरा", 0), ("phone", 0), ("नंबर", 0), ("है।", 0), ("कल", 1), ("meeting", 1), ("में", 1),
            ("बात", 1), ("करेंगे।", 1)],
    "HG2": [("ऑफिस", 0), ("में", 0), ("आज", 0), ("बहुत", 0), ("काम", 0), ("है।", 0), ("ठीक", 1), ("है", 1),
            ("मैं", 1), ("laptop", 1), ("लाऊंगा।", 1)],
}


def make_golden(root, clips=None, refs=None, hyps=None, configs=("C1", "C2", "C3", "C4"), extra=None):
    """Synthetic golden dir per C-06: golden.json, audio, refs, refs.lock, Deepgram-shaped caches."""
    root = Path(root)
    clips = clips if clips is not None else [
        {"id": "EN1", "class": "en", "speakers": 2}, {"id": "HG1", "class": "hinglish", "speakers": 2},
        {"id": "HG2", "class": "hinglish", "speakers": 2}]
    refs = refs or {"EN1": REF_EN, "HG1": REF_HG1, "HG2": REF_HG2}
    hyps = hyps or {}
    (root / "audio").mkdir(parents=True, exist_ok=True)
    (root / "refs").mkdir(exist_ok=True)
    g = {"convention": "codemix-v1", "basis": "public-set", "clips": [], **(extra or {})}
    for c in clips:
        f = f"audio/{c['id']}.wav"
        (root / f).write_bytes(b"RIFF-synthetic-" + c["id"].encode())
        (root / f"refs/{c['id']}.txt").write_text(refs[c["id"]], encoding="utf-8")
        g["clips"].append({**c, "file": f, "source": {"dataset": "synthetic", "licence": "CC0-1.0", "item": c["id"]}})
        sha = hashlib.sha256((root / f).read_bytes()).hexdigest()
        for cfg in configs:
            p = ev.cache_file(root, sha, cfg, ev.query(cfg))
            p.parent.mkdir(parents=True, exist_ok=True)
            pairs = hyps.get((c["id"], cfg), HYP.get(c["id"], []))
            p.write_text(json.dumps(response(pairs, "hi" if cfg == "C4" else None), ensure_ascii=False), encoding="utf-8")
    (root / "golden.json").write_text(json.dumps(g, ensure_ascii=False), encoding="utf-8")
    write_lock(root)
    return root


def write_lock(root):
    g = json.loads((Path(root) / "golden.json").read_text(encoding="utf-8"))
    (Path(root) / "refs.lock").write_text(ev.lock_text(Path(root), ev.ref_paths(g)), encoding="utf-8")


# ---------------------------------------------------------------- Task 1

def test_skel_vectors():
    a = [ev.skel(t) for t in ev.norm("मेरा phone नंबर है!")]
    b = [ev.skel(t) for t in ev.norm("mera fone nambar hai")]
    assert a == b == ["mera", "fone", "nambar", "hai"], (a, b)
    assert ev.skel("मेरी") != ev.skel("मेरा")
    assert ev.skel("ऑफिस") == ev.skel("ओफिस") and re.fullmatch(r"[a-z0-9]+", ev.skel("ऑफिस"))
    assert ev.skel("कल") == "kal"
    assert ev.skel("ज़रूर") == ev.skel("zaroor") == ev.skel("jarur")
    assert ev.norm("um हम्म हम ok।") == ["हम", "ok"]
    sample = "मेरा फ़ोन नंबर कल मीटिंग में ज़रूर ऑफिस ड़ ँ ं 123 phone weekly quick".split()
    for t in sample:
        assert re.fullmatch(r"[a-z0-9]*", ev.skel(t)), (t, ev.skel(t))
    assert len(ev.words([("मेरा phone !! नंबर", "S1")])) == 3  # one token in, at most one out
    ok("skel_vectors")


def per_clip(m_vals, c_vals, m="C1", c="C3"):
    out = {}
    for i, (a, b) in enumerate(zip(m_vals, c_vals)):
        out[f"k{i}"] = {"C1": a, "C2": a, "C3": b if c == "C3" else a, "C4": b if c == "C4" else a}
    return out


def decide_with(c, c_wer, c4_hi_all=False, c4_wer=None):
    wer = {"C1": F(10, 100), "C2": F(10, 100), "C3": F(20, 100), "C4": F(20, 100)}
    cer = {"C1": F(5, 100), "C2": F(5, 100), "C3": F(9, 100), "C4": F(9, 100)}
    wer[c], cer[c] = c_wer, F(4, 100)
    if c4_wer is not None:
        wer["C4"] = c4_wer
    spk = {k: F(9, 10) for k in wer}
    pc = per_clip([F(1, 10)] * 3, [F(1, 20)] * 3, c=c)
    return ev.decide(wer, cer, spk, pc, c4_hi_all)


def test_replace_exactly_2pp_no():
    for c in ("C3", "C4"):
        d, note, _ = decide_with(c, F(10, 100) - 2 * PP)
        assert d == "C1" and note.startswith("no challenger"), (c, d, note)
    ok("replace_exactly_2pp_no")


def test_replace_above_2pp_yes():
    eps = F(1, 10000)
    d, note, _ = decide_with("C4", F(10, 100) - 2 * PP - eps)
    assert d == "C4", d
    d, note, esc = decide_with("C3", F(10, 100) - 2 * PP - eps)
    assert note.startswith("C3 won rule 3") and d == "C1" and esc, (d, note)
    # majority and CER direction are also required
    wer = {"C1": F(10, 100), "C2": F(10, 100), "C3": F(10, 100), "C4": F(5, 100)}
    cer = {"C1": F(5, 100), "C2": F(5, 100), "C3": F(5, 100), "C4": F(6, 100)}
    spk = {k: F(9, 10) for k in wer}
    assert ev.decide(wer, cer, spk, per_clip([F(1, 10)] * 3, [F(1, 20)] * 3, c="C4"), False)[0] == "C1"
    cer["C4"] = F(4, 100)
    pc = per_clip([F(1, 10)] * 3, [F(1, 20), F(2, 10), F(2, 10)], c="C4")
    assert ev.decide(wer, cer, spk, pc, False)[0] == "C1"
    ok("replace_above_2pp_yes")


def test_script_share_90_inclusive():
    assert ev.script_policy(F(9, 10), F(9, 10)).startswith("P1")
    assert ev.script_policy(F(899, 1000), F(9, 10)).startswith("P3")
    assert ev.script_policy(F(9, 10), F(899, 1000)).startswith("P2")
    assert ev.script_policy(F(899, 1000), F(899, 1000)) is None
    assert ev.script_policy(None, F(1)) is None
    ok("script_share_90_inclusive")


def test_english_guard_inclusive():
    wer_en = {"C1": F(12, 100), "C4": F(10, 100)}
    assert ev.english_guard("C1", wer_en)
    wer_en["C1"] += F(1, 10000)
    assert not ev.english_guard("C1", wer_en)
    ok("english_guard_inclusive")


def test_tie_speaker_then_c1():
    w = {"C1": F(10, 100), "C2": F(10, 100)}
    assert ev.choose_multi(w, {"C1": F(8, 10), "C2": F(9, 10)}) == "C2"
    assert ev.choose_multi(w, {"C1": F(9, 10), "C2": F(9, 10)}) == "C1"
    assert ev.choose_multi(w, {"C1": F(9, 10), "C2": F(8, 10)}) == "C1"
    assert ev.choose_multi({"C1": F(10, 100), "C2": F(9, 100)}, {"C1": F(9, 10), "C2": F(9, 10)}) == "C2"
    assert ev.choose_multi({"C1": F(10, 100), "C2": F(9, 100) + F(1, 10000)},
                           {"C1": F(9, 10), "C2": F(9, 10)}) == "C1"
    ok("tie_speaker_then_c1")


def test_c4_within_1pp():
    c3 = F(10, 100) - 3 * PP
    assert decide_with("C3", c3, True, c3 + PP)[0] == "C4"
    assert decide_with("C3", c3, True, c3 + PP + F(1, 10000))[0] == "C1"
    assert decide_with("C3", c3, False, c3)[0] == "C1"
    ok("c4_within_1pp")


def test_zero_clips_exit2():
    with tempfile.TemporaryDirectory() as d:
        Path(d, "golden.json").write_text(json.dumps({"basis": "public-set", "clips": []}))
        code, out, err = run(["score", "--golden", d])
        assert code == 2 and "golden.json" in err and not out, (code, err)
    with tempfile.TemporaryDirectory() as d:
        code, _, err = run(["score", "--golden", d])
        assert code == 2 and "golden.json" in err
    ok("zero_clips_exit2")


def test_empty_ref_refused():
    with tempfile.TemporaryDirectory() as d:
        make_golden(d)
        Path(d, "refs/HG1.txt").write_text("", encoding="utf-8")
        write_lock(d)
        code, _, err = run(["score", "--golden", d])
        assert code == 2 and "EMPTY REFERENCE: refs/HG1.txt" in err, (code, err)
    ok("empty_ref_refused")


def test_empty_hyp_wer_1():
    m = ev.clip_metrics(ev.words([("मेरा phone नंबर", "S1")]), [])
    assert F(m["err_skel"], m["n_skel"]) == 1 and F(m["err_strict"], m["n_strict"]) == 1
    assert F(m["err_cer"], m["n_cer"]) == 1
    ok("empty_hyp_wer_1")


def test_speaker_permutation_invariant():
    ref = ev.words([("a b c", "S1"), ("d e", "S2"), ("f g h", "S3")])
    labels = [0, 0, 0, 1, 1, 2, 2, 1]
    swap = {0: 2, 1: 0, 2: 1}
    h1 = ev.words([(w, f"H{s}") for w, s in zip("a b c d e f g h".split(), labels)])
    h2 = ev.words([(w, f"H{swap[s]}") for w, s in zip("a b c d e f g h".split(), labels)])
    m1, m2 = ev.clip_metrics(ref, h1), ev.clip_metrics(ref, h2)
    assert m1["spk_agree"] == m2["spk_agree"] == 7 and m1["spk_pairs"] == 8, (m1, m2)
    many = [(f"S{i}", f"H{i}") for i in range(9)]
    try:
        ev.best_mapping(many)
        raise AssertionError("more than 8 labels must exit 2")
    except ev.Fail as e:
        assert e.code == 2
    ok("speaker_permutation_invariant")


def test_clip_order_invariant():
    with tempfile.TemporaryDirectory() as a, tempfile.TemporaryDirectory() as b:
        make_golden(a)
        make_golden(b, clips=[{"id": "HG2", "class": "hinglish", "speakers": 2},
                              {"id": "EN1", "class": "en", "speakers": 2},
                              {"id": "HG1", "class": "hinglish", "speakers": 2}])
        ca, oa, _ = run(["score", "--golden", a])
        cb, ob, _ = run(["score", "--golden", b])
        assert ca == cb == 0 and oa == ob, (oa, ob)
        rows = [ln.split(" | ")[0:3:2] for ln in oa.splitlines() if re.match(r"^\| (EN|HG)", ln)]
        assert rows == sorted(rows), rows
    ok("clip_order_invariant")


def test_fractions_only():
    tree = ast.parse(EVAL.read_text(encoding="utf-8"))
    floats = [n.lineno for n in ast.walk(tree) if isinstance(n, ast.Constant) and isinstance(n.value, float)]
    assert not floats, f"float literals at lines {floats}"
    display = {n.name: n for n in ast.walk(tree) if isinstance(n, ast.FunctionDef) and n.name == "num"}
    allowed = {id(x) for x in ast.walk(display["num"])}
    calls = [n.lineno for n in ast.walk(tree) if isinstance(n, ast.Call) and getattr(n.func, "id", "") == "float"
             and id(n) not in allowed]
    assert not calls, f"float() outside the display helper at lines {calls}"
    # the boundaries hold exactly only with Fraction arithmetic
    assert F(1, 10) - F(8, 100) == 2 * PP and not (0.1 - 0.08 == 0.02)
    ok("fractions_only")


def test_strength_6_full():
    assert [ev.strength(n) for n in (3, 5, 6, 7)] == ["WEAKER", "WEAKER", "FULL", "FULL"]
    ok("strength_6_full")


OFFLINE_RUNNER = """
import runpy, socket, sys, urllib.request
def boom(*a, **k):
    raise RuntimeError("network access attempted")
urllib.request.urlopen = boom
socket.socket = boom
socket.create_connection = boom
path = sys.argv[1]
sys.argv = [path] + sys.argv[2:]
runpy.run_path(path, run_name="__main__")
"""


def test_score_synthetic_offline():
    with tempfile.TemporaryDirectory() as d:
        make_golden(d, hyps={("HG1", "C3"): [("मेरा", 0), ("फ़ोन", 0), ("नंबर", 0)]})
        p = subprocess.run([sys.executable, "-I", "-c", OFFLINE_RUNNER, str(EVAL), "score", "--golden", d],
                           capture_output=True, text=True)
        assert p.returncode == 0, p.stderr
        out = p.stdout.splitlines()
        assert out[0] == "BASIS: public-set", out[0]
        for prefix in ("DEFAULT-MODE: C1", "SCRIPT-POLICY: P1", "ENGLISH-GUARD: PASS", "SPEAKER-GUARD: PASS",
                       "DECISION-STRENGTH: WEAKER", "PROCESSING-TIME: MEASUREMENT UNAVAILABLE",
                       "TOKENS-PER-HOUR: MEASUREMENT UNAVAILABLE", "LEDGER-TOTAL-USD (LIST-PRICE ESTIMATE): 0.0000"):
            assert any(ln.startswith(prefix) for ln in out), (prefix, out)
        assert out[-1] == "COMPLETE: no"
        order = [next(i for i, ln in enumerate(out) if ln.startswith(k)) for k in
                 ("BASIS", "DEFAULT-MODE", "SCRIPT-POLICY", "ENGLISH-GUARD", "SPEAKER-GUARD", "DECISION-STRENGTH",
                  "PROCESSING-TIME", "TOKENS-PER-HOUR", "LEDGER-TOTAL-USD", "COMPLETE")]
        assert order == sorted(order), order
        assert "मेरा" not in p.stdout and "phone" not in p.stdout  # no transcript text
        assert len(list(Path(d, "results").glob("*.json"))) == 1
        Path(d, "refs/EN1.txt").write_text(REF_EN + "S1: edited\n", encoding="utf-8")
        p = subprocess.run([sys.executable, "-I", "-c", OFFLINE_RUNNER, str(EVAL), "score", "--golden", d],
                           capture_output=True, text=True)
        assert p.returncode == 2 and "REFS-LOCK MISMATCH" in p.stderr, (p.returncode, p.stderr)
    ok("score_synthetic_offline")


# ---------------------------------------------------------------- Task 2

KEY = "fake-test-key-fake-test-key"  # synthetic, never a real credential


class FakeOpener:
    """Stands in for urlopen; answer(req) returns (status, body bytes)."""

    def __init__(self, answer=None, before=None):
        self.calls, self.answer, self.before = [], answer or (lambda req: (200, b"{}")), before

    def __call__(self, req, timeout=None):
        if self.before:
            self.before(req)
        self.calls.append(req)
        status, body = self.answer(req)
        if status != 200:
            raise urllib.error.HTTPError(req.full_url, status, "err", {}, io.BytesIO(body))
        return io.BytesIO(body)


def dg_answer(req):
    return 200, json.dumps(response([("hello", 0), ("world", 1)])).encode()


@contextlib.contextmanager
def harness(opener, duration=F(300), cap=None):
    """Install the fake opener, a fake key reader and a fixed ffprobe duration."""
    saved = ev.OPENER, ev.read_key, ev.duration_s, ev.os.environ.get("MARKORA_STT_CAP_USD")
    ev.OPENER, ev.read_key, ev.duration_s = opener, (lambda svc: KEY), (lambda path: duration)
    if cap is not None:
        ev.os.environ["MARKORA_STT_CAP_USD"] = cap
    try:
        yield
    finally:
        ev.OPENER, ev.read_key, ev.duration_s = saved[:3]
        ev.os.environ.pop("MARKORA_STT_CAP_USD", None)
        if saved[3] is not None:
            ev.os.environ["MARKORA_STT_CAP_USD"] = saved[3]


COVERAGE = {"languages_pinned_utc": "2026-12-02T00:00:00Z", "untested": ["ab", "ady", "ak"],
            "items": [{"id": "COV-fr", "lang": "fr", "multi": True, "metric": "wer"},
                      {"id": "COV-ja", "lang": "ja", "multi": True, "metric": "cer"},
                      {"id": "COV-brx", "lang": "brx", "multi": False, "metric": "wer"}]}
COV_REF = {"COV-fr": "S1: Le chat dort, sur le tapis.\n", "COV-ja": "S1: 猫は 寝ている\n", "COV-brx": "S1: बर' आं\n"}


def make_full(root, coverage=True, long=True):
    """Golden dir with clips (C1-C4 caches), a long file and coverage items (no L/M caches)."""
    extra = {}
    if long:
        extra["long"] = {"id": "LONG", "file": "audio/LONG.wav", "source": {}}
    if coverage:
        extra["coverage"] = {**COVERAGE, "items": [{**i, "file": f"coverage/{i['id']}.wav", "source": {}}
                                                   for i in COVERAGE["items"]]}
    root = Path(root)
    if coverage:  # coverage refs exist before make_golden writes refs.lock
        (root / "coverage").mkdir(parents=True, exist_ok=True)
        for i in COVERAGE["items"]:
            (root / f"coverage/{i['id']}.wav").write_bytes(b"RIFF-cov-" + i["id"].encode())
            (root / f"coverage/{i['id']}.txt").write_text(COV_REF[i["id"]], encoding="utf-8")
    make_golden(root, extra=extra)
    if long:
        (root / "audio/LONG.wav").write_bytes(b"RIFF-synthetic-long")
    return root


def golden_of(root):
    return json.loads((Path(root) / "golden.json").read_text(encoding="utf-8"))


def test_query_fixed_options():
    assert ev.FIXED_OPTIONS == ("model=nova-3&smart_format=true&punctuate=true&diarize_model=v2"
                                "&utterances=true&mip_opt_out=true")
    assert ev.query("C1") == ("diarize_model=v2&language=multi&mip_opt_out=true&model=nova-3"
                              "&punctuate=true&smart_format=true&utterances=true")
    from urllib.parse import parse_qsl
    qs = [ev.query(c) for c in ("C1", "C2", "C3", "C4")] + [ev.query("C5", keyterms=["a b"] * 5),
                                                             ev.query("L", lang="fr"), ev.query("M")]
    for q in qs:
        p = parse_qsl(q)
        assert ("mip_opt_out", "true") in p and all(k != "diarize" for k, _ in p) and p == sorted(p), q
    assert [v for k, v in parse_qsl(ev.query("C2")) if k == "language_hint"] == ["en", "hi"]
    assert sum(k == "keyterm" for k, _ in parse_qsl(qs[4])) == 5
    with tempfile.TemporaryDirectory() as d:
        make_golden(d)
        Path(d, "keyterms.txt").write_text("Markora\nDeepgram\n\nPlaud\nHinglish\n", encoding="utf-8")
        op = FakeOpener(dg_answer)
        with harness(op):
            code, _, err = run(["transcribe", "--golden", d, "--configs", "C5"])
        assert code == 2 and "keyterms.txt has 4" in err and not op.calls, (code, err)
        Path(d, "keyterms.txt").write_text("Markora\nDeepgram\nPlaud\nHinglish\nNova\n", encoding="utf-8")
        with harness(op):
            code, _, err = run(["transcribe", "--golden", d, "--configs", "C5"])
        assert code == 0 and len(op.calls) == 3, (code, err)
        assert all(parse_qsl(c.full_url.split("?", 1)[1]).count(("keyterm", "Nova")) == 1 for c in op.calls)
        led = [json.loads(ln) for ln in Path(d, "cache/ledger.jsonl").read_text().splitlines()]
        assert all(F(e["list_usd"]) == F(300, 60) * (F("0.0052") + F("0.0013")) for e in led), led
    ok("query_fixed_options")


def test_coverage_configs():
    with tempfile.TemporaryDirectory() as d:
        make_full(d)
        g = golden_of(d)
        ids = lambda js: sorted(j[0] for j in js)
        assert ids(ev.jobs(Path(d), g, ["C1", "C3"], False)) == ["EN1", "EN1", "HG1", "HG1", "HG2", "HG2"]
        assert ids(ev.jobs(Path(d), g, ["C1", "C2"], True)) == ["LONG", "LONG"]
        lj = ev.jobs(Path(d), g, ["L"], False)
        assert ids(lj) == ["COV-brx", "COV-fr", "COV-ja"]
        assert {j[0]: j[3] for j in lj}["COV-ja"] == ev.query("L", lang="ja")
        assert ids(ev.jobs(Path(d), g, ["M"], False)) == ["COV-fr", "COV-ja"]
        assert ids(ev.jobs(Path(d), g, ["L", "M"], True)) == ["COV-brx", "COV-fr", "COV-fr", "COV-ja", "COV-ja"]
    ok("coverage_configs")


def test_refs_freeze():
    with tempfile.TemporaryDirectory() as d:
        make_full(d)
        Path(d, "coverage/COV-ja.txt").unlink()
        op = FakeOpener(dg_answer)
        with harness(op):
            code, _, err = run(["transcribe", "--golden", d, "--configs", "C1"])
        assert code == 3 and "coverage/COV-ja.txt" in err and not op.calls, (code, err)
    with tempfile.TemporaryDirectory() as d:
        make_full(d)
        lock = Path(d, "refs.lock")
        want = lock.read_text()
        lock.unlink()
        seen = []
        op = FakeOpener(dg_answer, before=lambda req: seen.append(lock.is_file() and lock.read_text() == want))
        with harness(op):  # L: coverage items have no cache yet, so requests are really sent
            code, _, _ = run(["transcribe", "--golden", d, "--configs", "L"])
        assert code == 0 and len(seen) == 3 and all(seen), seen
        assert lock.read_text() == want and all("  " in ln for ln in want.splitlines())
        assert [ln.split("  ")[1] for ln in want.splitlines()] == sorted(ln.split("  ")[1] for ln in want.splitlines())
        before = lock.stat().st_mtime_ns
        with harness(FakeOpener(dg_answer)):
            assert run(["transcribe", "--golden", d, "--configs", "C2"])[0] == 0
        assert lock.stat().st_mtime_ns == before and lock.read_text() == want
        Path(d, "refs/HG1.txt").write_text(REF_HG1 + "S1: changed\n", encoding="utf-8")
        op = FakeOpener(dg_answer)
        with harness(op):
            code, _, err = run(["transcribe", "--golden", d, "--configs", "C3"])
        assert code == 3 and not op.calls and lock.read_text() == want, (code, err)
    ok("refs_freeze")


def ledger_with(d, usd):
    p = Path(d, "cache/ledger.jsonl")
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(json.dumps({"utc": "x", "item": "old", "config": "C1", "duration_s": "60", "list_usd": usd}) + "\n")


def test_cap_boundary():
    rate = F("0.0052")
    # 4.90 + 0.20 > 5.00: refused before any request. 4.90 + 0.10 = 5.00: the first clip is sent;
    # the second clip then projects 5.00 + 0.10 > 5.00 and is refused.
    for projected, want_code, want_calls in ((F("0.20"), 4, 0), (F("0.10"), 4, 1)):
        with tempfile.TemporaryDirectory() as d:
            make_golden(d, clips=[{"id": "EN1", "class": "en", "speakers": 2},
                                  {"id": "HG1", "class": "hinglish", "speakers": 2},
                                  {"id": "HG2", "class": "hinglish", "speakers": 2}], configs=())
            ledger_with(d, "4.90")
            op = FakeOpener(dg_answer)
            with harness(op, duration=projected * 60 / rate, cap="5.00"):
                code, _, err = run(["transcribe", "--golden", d, "--configs", "C1"])
            assert len(op.calls) == want_calls and code == want_code, (projected, code, err)
            if want_code == 4:
                assert "MARKORA_STT_CAP_USD" in err
    ok("cap_boundary")


def test_cache_hit_no_request():
    with tempfile.TemporaryDirectory() as d:
        make_golden(d, configs=())
        op = FakeOpener(dg_answer)
        with harness(op):
            assert run(["transcribe", "--golden", d, "--configs", "C1"])[0] == 0
        assert len(op.calls) == 3
        led = Path(d, "cache/ledger.jsonl").read_text().splitlines()
        assert len(led) == 3 and json.loads(led[0])["config"] == "C1"
        assert F(json.loads(led[0])["list_usd"]) == F(300, 60) * F("0.0052")
        op2 = FakeOpener(dg_answer)
        with harness(op2):
            assert run(["transcribe", "--golden", d, "--configs", "C1"])[0] == 0
        assert not op2.calls and len(Path(d, "cache/ledger.jsonl").read_text().splitlines()) == 3
        req = op.calls[0]
        assert req.get_method() == "POST" and req.full_url.startswith("https://api.deepgram.com/v1/listen?")
        assert req.get_header("Content-type") == "audio/wav" and req.data.startswith(b"RIFF")
        metas = list(Path(d, "cache").glob("*/C1-*.meta.json"))
        assert len(metas) == 3 and not list(Path(d, "cache").rglob("*.tmp"))
        m = json.loads(metas[0].read_text())
        assert m["status"] == 200 and m["config"] == "C1" and m["query"] == ev.query("C1") and "wall_s" in m
    ok("cache_hit_no_request")


def test_non200_writes_nothing():
    with tempfile.TemporaryDirectory() as d:
        make_golden(d, configs=())
        op = FakeOpener(lambda req: (500, b'{"err":"boom","echo":"Token ' + KEY.encode() + b'"}'))
        with harness(op):
            code, out, err = run(["transcribe", "--golden", d, "--configs", "C1"])
        assert code == 1 and len(op.calls) == 1 and "500" in out + err, (code, out, err)
        assert KEY not in out + err
        assert not list(Path(d).rglob("C1-*")) and not Path(d, "cache/ledger.jsonl").exists()
    ok("non200_writes_nothing")


def test_coverage_4xx_recorded():
    with tempfile.TemporaryDirectory() as d:
        make_full(d)
        def ans(req):
            return (400, b'{"err":"INVALID_QUERY_PARAMETER ' + KEY.encode() + b'"}') if "language=brx" in req.full_url \
                else dg_answer(req)
        op = FakeOpener(ans)
        with harness(op):
            code, _, err = run(["transcribe", "--golden", d, "--configs", "L"])
        assert code == 0 and len(op.calls) == 3, (code, err)
        errs = list(Path(d, "cache").glob("*/L-*.error.json"))
        assert len(errs) == 1
        e = json.loads(errs[0].read_text())
        assert e["status"] == 400 and KEY not in errs[0].read_text()
        assert len([f for f in Path(d, "cache").glob("*/L-*") if re.fullmatch(r"L-[0-9a-f]{12}\.json", f.name)]) == 2
        for f in Path(d, "cache").glob("*/C1-*"):  # make_full pre-caches C1; remove so C1 is really sent
            f.unlink()
        op = FakeOpener(lambda req: (400, b"bad"))
        with harness(op):
            code, _, _ = run(["transcribe", "--golden", d, "--configs", "C1"])
        assert code == 1 and len(op.calls) == 1 and not list(Path(d, "cache").glob("*/C1-*"))
    ok("coverage_4xx_recorded")


def write_cov_cache(d, item, cfg, resp=None, status=None):
    g = golden_of(d)
    it = next(i for i in g["coverage"]["items"] if i["id"] == item)
    sha = hashlib.sha256(Path(d, it["file"]).read_bytes()).hexdigest()
    q = ev.query(cfg, lang=it["lang"])
    p = ev.cache_file(Path(d), sha, cfg, q, ".error.json" if status else ".json")
    p.parent.mkdir(parents=True, exist_ok=True)
    p.write_text(json.dumps({"status": status, "body": "x"} if status else resp, ensure_ascii=False), encoding="utf-8")


def text_resp(text):
    r = response([(w, 0) for w in text.split()])
    r["results"]["channels"][0]["alternatives"][0]["transcript"] = text
    return r


def write_long_and_tokens(d, configs=("C1", "C2"), duration=1800.0):
    sha = hashlib.sha256(Path(d, "audio/LONG.wav").read_bytes()).hexdigest()
    for c in configs:
        p = ev.cache_file(Path(d), sha, c, ev.query(c))
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(json.dumps(response([("hello", 0), ("world", 1)], duration=duration)))
        ev.cache_file(Path(d), sha, c, ev.query(c), ".meta.json").write_text(json.dumps({"wall_s": "42.0"}))
        for m in ev.MODELS:
            for lay in ("S1", "S2"):
                Path(p.parent, f"tokens-{m}-{lay}-{c}.json").write_text(json.dumps({"input_tokens": 1100}))
                Path(p.parent, f"tokens-{m}-{lay}-baseline.json").write_text(json.dumps({"input_tokens": 100}))


def test_coverage_informational():
    with tempfile.TemporaryDirectory() as d:
        make_full(d)
        write_long_and_tokens(d)
        _, before, _ = run(["score", "--golden", d])
        write_cov_cache(d, "COV-fr", "L", text_resp("le chat dort sur un tapis"))
        write_cov_cache(d, "COV-ja", "L", text_resp("猫は寝て いる"))
        write_cov_cache(d, "COV-brx", "L", status=400)
        write_cov_cache(d, "COV-fr", "M", text_resp("le chat dort sur le tapis"))
        code, mid, err = run(["score", "--golden", d])
        assert code == 0, err
        lines = mid.splitlines()
        assert "COVERAGE fr L WER 16.67 n=6" in lines, lines
        assert "COVERAGE ja L CER 0.00 n=6" in lines, lines
        assert "COVERAGE fr M WER 0.00 n=6" in lines
        assert any(ln.startswith("COVERAGE brx L ERROR 400") for ln in lines)
        assert "COVERAGE (informational, never part of the decision, D-34)" in lines
        assert "COVERAGE-UNTESTED (3): ab ady ak — no free gold source" in lines
        assert lines[-1] == "COMPLETE: no"  # M missing for the multi item ja
        cov = [ln for ln in lines if re.match(r"^COVERAGE \S+ [LM] ", ln)]
        assert cov == sorted(cov, key=lambda ln: ln.split()[1:3]), cov
        write_cov_cache(d, "COV-ja", "M", text_resp("猫は 寝ている"))
        _, after, _ = run(["score", "--golden", d])
        assert after.splitlines()[-1] == "COMPLETE: yes"
        pick = lambda o: [ln for ln in o.splitlines() if ln.split(":")[0] in
                          ("DEFAULT-MODE", "SCRIPT-POLICY", "ENGLISH-GUARD", "SPEAKER-GUARD", "DECISION-STRENGTH")]
        assert pick(before) == pick(mid) == pick(after) and len(pick(after)) == 5
        assert "猫" not in after and "chat" not in after
    ok("coverage_informational")


def test_three_subcommands():
    p = ev.parser()
    sub = next(a for a in p._actions if isinstance(a, ev.argparse._SubParsersAction))
    assert sorted(sub.choices) == ["score", "tokens", "transcribe"]
    ok("three_subcommands")


def test_tokens_layouts():
    r = response([("namaste", 0), ("ji", 0), ("hello", 1)])
    r["results"]["utterances"][1]["start"] = 3725.4
    assert ev.s1_text(r) == "[00:00:00] S0: namaste ji\n[01:02:05] S1: hello"
    b1 = ev.token_body("claude-haiku-5-5", "S1", r)
    assert b1["model"] == "claude-haiku-5-5" and b1["messages"][0]["role"] == "user"
    c1 = b1["messages"][0]["content"]
    assert c1[0] == {"type": "text", "text": ev.s1_text(r)} and c1[1] == {"type": "text", "text": "Summarize."}
    b2 = ev.token_body("claude-opus-5-5", "S2", r)
    doc = b2["messages"][0]["content"][0]
    assert doc["type"] == "document" and doc["citations"] == {"enabled": True}
    assert doc["source"]["type"] == "content" and len(doc["source"]["content"]) == 2
    assert doc["source"]["content"][0] == {"type": "text", "text": "[u0 00:00:00-00:00:01 S0] namaste ji"}
    for lay in ("S1", "S2"):
        base = json.dumps(ev.token_body("claude-opus-5-5", lay, None))
        assert "namaste" not in base and len(base) < len(json.dumps(ev.token_body("claude-opus-5-5", lay, r)))
    with tempfile.TemporaryDirectory() as d:
        make_full(d, coverage=False)
        op = FakeOpener()
        with harness(op):
            code, _, err = run(["tokens", "--golden", d, "--configs", "C1,C2"])
        assert code == 2 and "MISSING" in err and not op.calls, (code, err)
        write_long_and_tokens(d, duration=1800.0)
        sha = hashlib.sha256(Path(d, "audio/LONG.wav").read_bytes()).hexdigest()
        for f in Path(d, "cache", sha).glob("tokens-*"):
            f.unlink()
        def ans(req):
            body = json.loads(req.data)
            return 200, json.dumps({"input_tokens": 100 if "namaste" not in req.data.decode() and "hello" not in
                                    req.data.decode() else 1100}).encode()
        op = FakeOpener(ans)
        with harness(op):
            code, _, err = run(["tokens", "--golden", d, "--configs", "C1,C2"])
        assert code == 0, err
        assert len(op.calls) == 3 * 2 * 3  # 3 models x 2 layouts x (2 configs + baseline)
        req = op.calls[0]
        assert req.full_url == "https://api.anthropic.com/v1/messages/count_tokens"
        assert req.get_header("Anthropic-version") == "2026-10-21" and req.get_header("X-api-key") == KEY
        assert len(list(Path(d, "cache", sha).glob("tokens-*.json"))) == 18
        op2 = FakeOpener()
        with harness(op2):
            assert run(["tokens", "--golden", d, "--configs", "C1,C2"])[0] == 0 and not op2.calls
        _, out, _ = run(["score", "--golden", d])
        assert "TOKENS-PER-HOUR claude-opus-5-5 S1 C1: 2000" in out.splitlines(), out
        assert "PROCESSING-TIME C1: 42.0 s wall for 1800.0 s audio" in out.splitlines()
    ok("tokens_layouts")


def test_key_reader_only():
    calls = []
    real = ev.subprocess.run
    ev.subprocess.run = lambda argv, **kw: calls.append(argv) or subprocess.CompletedProcess(argv, 0, KEY + "\n", "")
    try:
        assert ev.read_key("markora-deepgram") == KEY
    finally:
        ev.subprocess.run = real
    import getpass
    assert calls == [["security", "find-generic-password", "-s", "markora-deepgram", "-a", getpass.getuser(), "-w"]]
    src = EVAL.read_text(encoding="utf-8")
    tree = ast.parse(src)
    fn = {n.name: n for n in ast.walk(tree) if isinstance(n, ast.FunctionDef)}
    sec = [n for n in ast.walk(tree) if isinstance(n, ast.Constant) and n.value == "security"]
    assert len(sec) == 1 and sec[0] in list(ast.walk(fn["read_key"])), "security only inside read_key"
    env_keys = re.findall(r"environ(?:\.get)?\(?\[?[\"']([A-Z_]+)", src)
    assert set(env_keys) <= {"MARKORA_GOLDEN_DIR", "MARKORA_STT_CAP_USD"}, env_keys
    with tempfile.TemporaryDirectory() as d:
        make_golden(d, configs=())
        op = FakeOpener(lambda req: (200, json.dumps(response([("hi", 0)])).encode()))
        with harness(op):
            code, out, err = run(["transcribe", "--golden", d, "--configs", "C1"])
        assert code == 0 and op.calls[0].get_header("Authorization") == "Token " + KEY
        assert KEY not in out + err and KEY not in op.calls[0].full_url
        for f in Path(d).rglob("*"):
            if f.is_file():
                assert KEY.encode() not in f.read_bytes(), f
    ok("key_reader_only")


if __name__ == "__main__":
    failed = []
    for name, fn in list(globals().items()):
        if name.startswith("test_") and callable(fn):
            try:
                fn()
            except Exception as e:  # report every failing test, then exit non-zero
                failed.append(name)
                print(f"FAIL {name[5:]}: {type(e).__name__}: {e}"[:400])
    sys.exit(1 if failed else 0)
