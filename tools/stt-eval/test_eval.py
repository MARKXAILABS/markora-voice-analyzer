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


if __name__ == "__main__":
    for name, fn in list(globals().items()):
        if name.startswith("test_") and callable(fn):
            fn()
