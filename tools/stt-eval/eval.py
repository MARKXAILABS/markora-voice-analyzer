"""STT harness for SC-2 (C-06; D-07..D-14, D-33, D-34).

Subcommands: transcribe (the only one that spends money), score (offline), tokens.
Exit codes: 0 ok, 1 HTTP error, 2 missing input, 3 refs not frozen or mismatched, 4 cap.
Every threshold comparison uses fractions.Fraction built from integer counts.
"""
import argparse
import hashlib
import itertools
import json
import os
import re
import sys
import unicodedata
from datetime import datetime, timezone
from fractions import Fraction
from pathlib import Path

import jiwer
from indic_transliteration import sanscript

CLIP_CONFIGS = ("C1", "C2", "C3", "C4", "C5")
DECISION_CONFIGS = ("C1", "C2", "C3", "C4")
FILLERS = {"um", "umm", "uh", "uhh", "hmm", "hm", "mm", "हम्म"}
PP = Fraction(1, 100)  # one percentage point
MAX_LABELS = 8


class Fail(Exception):
    """Exit with a code after printing a message."""

    def __init__(self, code, msg):
        super().__init__(msg)
        self.code = code


# ---------------------------------------------------------------- text normalisation (D-09)

def norm(text):
    """NFC, lowercase, whitespace split, Unicode P* removed per token, fillers and empties dropped."""
    out = []
    for tok in unicodedata.normalize("NFC", text).lower().split():
        tok = "".join(ch for ch in tok if not unicodedata.category(ch).startswith("P"))
        if tok and tok not in FILLERS:
            out.append(tok)
    return out


CANDRA = str.maketrans({"ऑ": "ओ", "ॉ": "ो", "ॅ": "े", "ऍ": "ए"})
FOLDS = (("ph", "f"), ("aa", "a"), ("ee", "i"), ("ii", "i"), ("oo", "u"), ("uu", "u"),
         ("ei", "e"), ("w", "v"), ("z", "j"), ("q", "k"))


def skel(token):
    """Script-neutral folded Latin form of one norm() token; output matches ^[a-z0-9]*$."""
    t = unicodedata.normalize("NFC", token).translate(CANDRA)
    t = re.sub(r"([क-ह])(़?)$", "\\1\\2्", t)  # Hindi schwa deletion: कल -> kal, not kala
    t = sanscript.transliterate(t, sanscript.DEVANAGARI, sanscript.ITRANS)
    # Anusvara is homorganic: before a labial it is m (नंबर -> nambar), else n; chandrabindu -> n.
    t = re.sub(r"M(?=[pbm])", "m", t).replace("M", "n").replace(".N", "n").lower()
    t = re.sub(r"[^a-z0-9]", "", t)
    for a, b in FOLDS:
        t = t.replace(a, b)
    return re.sub(r"(.)\1+", r"\1", t)


def script_of(token):
    if any("ऀ" <= ch <= "ॿ" for ch in token):
        return "deva"
    if any("a" <= ch <= "z" for ch in token):
        return "latn"
    return None


def words(pairs):
    """[(text, speaker)] -> [(norm token, skel token, speaker)], dropping empty skeletons."""
    out = []
    for text, spk in pairs:
        for tok in norm(text):
            s = skel(tok)
            if s:
                out.append((tok, s, spk))
    return out


# ---------------------------------------------------------------- inputs

def rel(golden, path):
    return os.path.relpath(path, golden)


def sha256_file(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def load_golden(golden):
    p = golden / "golden.json"
    if not p.is_file():
        raise Fail(2, "MISSING: golden.json")
    g = json.loads(p.read_text(encoding="utf-8"))
    g.setdefault("clips", [])
    n = len(g["clips"])
    classes = [c["class"] for c in g["clips"]]
    if n < 3 or "en" not in classes or sum(c != "en" for c in classes) < 2:
        raise Fail(2, f"golden.json: needs at least 3 clips with 1 en and 2 hi|hinglish (has {n})")
    return g


def ref_paths(g):
    """Every reference golden.json names, as paths relative to DIR."""
    out = [f"refs/{c['id']}.txt" for c in g["clips"]]
    out += [f"coverage/{i['id']}.txt" for i in g.get("coverage", {}).get("items", [])]
    return sorted(out)


def lock_text(golden, paths):
    return "".join(f"{sha256_file(golden / p)}  {p}\n" for p in sorted(paths))


def read_ref(golden, path):
    """Reference lines `S<n>: text` -> [(text, 'S<n>')]; an empty reference is refused."""
    lines = [ln for ln in (golden / path).read_text(encoding="utf-8").splitlines() if ln.strip()]
    if not lines:
        raise Fail(2, f"EMPTY REFERENCE: {path}")
    out = []
    for ln in lines:
        m = re.match(r"^(S\d+): (.*)$", ln)
        if not m:
            raise Fail(2, f"BAD REFERENCE LINE in {path}: expected 'S<n>: text'")
        out.append((m.group(2), m.group(1)))
    return out


FIXED_OPTIONS = "model=nova-3&smart_format=true&punctuate=true&diarize_model=v2&utterances=true&mip_opt_out=true"
CONFIG_PARAMS = {
    "C1": [("language", "multi")],
    "C2": [("language", "multi"), ("language_hint", "hi"), ("language_hint", "en")],
    "C3": [("language", "hi")],
    "C4": [("detect_language", "true")],
    "C5": [("language", "multi")],
}


def query(config, lang=None, keyterms=()):
    """Canonical query: sorted (key, value) pairs, url-encoded (C-06)."""
    from urllib.parse import parse_qsl, urlencode
    pairs = parse_qsl(FIXED_OPTIONS)
    if config == "L":
        pairs.append(("language", lang))
    elif config == "M":
        pairs.append(("language", "multi"))
    else:
        pairs += CONFIG_PARAMS[config]
        if config == "C5":
            pairs += [("keyterm", k) for k in keyterms]
    assert all(k != "diarize" for k, _ in pairs) and ("mip_opt_out", "true") in pairs
    return urlencode(sorted(pairs))


def qhash(q):
    return hashlib.sha256(q.encode()).hexdigest()[:12]


def cache_file(golden, audio_sha, config, q, suffix=".json"):
    return golden / "cache" / audio_sha / f"{config}-{qhash(q)}{suffix}"


def read_keyterms(golden):
    p = golden / "keyterms.txt"
    if not p.is_file():
        return []
    return [ln.strip() for ln in p.read_text(encoding="utf-8").splitlines() if ln.strip()]


def hyp_words(resp):
    alt = resp["results"]["channels"][0]["alternatives"][0]
    return [(w.get("punctuated_word") or w["word"], f"H{w.get('speaker', 0)}") for w in alt.get("words", [])]


# ---------------------------------------------------------------- metrics

def counts(ref_tokens, hyp_tokens):
    """(errors, reference length, alignment chunks) via jiwer; an empty hypothesis is all deletions."""
    o = jiwer.process_words(" ".join(ref_tokens), " ".join(hyp_tokens))
    return o.substitutions + o.deletions + o.insertions, o.substitutions + o.deletions + o.hits, o.alignments[0]


def char_counts(ref_str, hyp_str):
    o = jiwer.process_characters(ref_str, hyp_str)
    return o.substitutions + o.deletions + o.insertions, o.substitutions + o.deletions + o.hits


def best_mapping(pairs):
    """Max agreements over injective maps hyp label -> ref label (exhaustive permutations)."""
    refs = sorted({r for r, _ in pairs})
    hyps = sorted({h for _, h in pairs})
    if len(refs) > MAX_LABELS or len(hyps) > MAX_LABELS:
        raise Fail(2, f"SPEAKER-LABELS: more than {MAX_LABELS} labels ({len(refs)} ref, {len(hyps)} hyp)")
    c = {}
    for p in pairs:
        c[p] = c.get(p, 0) + 1
    best = 0
    if len(hyps) <= len(refs):
        for perm in itertools.permutations(refs, len(hyps)):
            best = max(best, sum(c.get((r, h), 0) for h, r in zip(hyps, perm)))
    else:
        for perm in itertools.permutations(hyps, len(refs)):
            best = max(best, sum(c.get((r, h), 0) for r, h in zip(refs, perm)))
    return best


def clip_metrics(ref, hyp):
    """ref, hyp: [(norm, skel, speaker)] -> integer counts for one clip and config."""
    es, ns, _ = counts([w[0] for w in ref], [w[0] for w in hyp])
    ek, nk, chunks = counts([w[1] for w in ref], [w[1] for w in hyp])
    ec, nc = char_counts(" ".join(w[1] for w in ref), " ".join(w[1] for w in hyp))
    pairs, sc = [], {"deva": [0, 0], "latn": [0, 0]}
    for ch in chunks:
        if ch.type in ("equal", "substitute"):
            for i in range(ch.ref_end_idx - ch.ref_start_idx):
                r, h = ref[ch.ref_start_idx + i], hyp[ch.hyp_start_idx + i]
                pairs.append((r[2], h[2]))
                s = script_of(r[0])
                if ch.type == "equal" and s:
                    sc[s][1] += 1
                    sc[s][0] += script_of(h[0]) == s
    return {"err_strict": es, "n_strict": ns, "err_skel": ek, "n_skel": nk, "err_cer": ec, "n_cer": nc,
            "spk_agree": best_mapping(pairs) if pairs else 0, "spk_pairs": len(pairs),
            "hyp_speakers": len({w[2] for w in hyp}),
            "hc": sc["deva"], "ec": sc["latn"]}


def pooled(rows, num, den):
    n = sum(r[den] for r in rows)
    return Fraction(sum(r[num] for r in rows), n) if n else None


def share(rows, key):
    n = sum(r[key][1] for r in rows)
    return Fraction(sum(r[key][0] for r in rows), n) if n else None


def num(fr, digits):
    """Display only (never compared): a Fraction as a decimal string."""
    return "n/a" if fr is None else f"{float(fr):.{digits}f}"


def pct(fr):
    return "n/a" if fr is None else num(fr * 100, 2)


# ---------------------------------------------------------------- decision rules (D-11, D-12)

def choose_multi(wer, spk):
    """C1 vs C2: lower pooled WER_skel wins by at least 1.0 pp; within 1.0 pp is a tie that goes
    to higher pooled speaker accuracy, then to C1 (the simpler query)."""
    if wer["C2"] <= wer["C1"] - PP:
        return "C2"
    if wer["C1"] <= wer["C2"] - PP:
        return "C1"
    return "C2" if (spk["C2"] or 0) > (spk["C1"] or 0) else "C1"


def challenger_wins(m, c, wer, cer, per_clip):
    """C3/C4 replaces M only if > 2.0 pp lower pooled WER_skel, lower WER_skel on a majority of
    decision clips, and lower pooled CER_skel."""
    wins = sum(1 for clip in per_clip if per_clip[clip][c] < per_clip[clip][m])
    return wer[m] - wer[c] > 2 * PP and 2 * wins > len(per_clip) and cer[c] < cer[m]


def decide(wer, cer, spk, per_clip, c4_hi_all):
    """Returns (default config, note, escalate reasons)."""
    m = choose_multi(wer, spk)
    q = [c for c in ("C3", "C4") if challenger_wins(m, c, wer, cer, per_clip)]
    if "C3" in q and ("C4" not in q or wer["C3"] < wer["C4"]):
        if c4_hi_all and wer["C4"] - wer["C3"] <= PP:
            return "C4", "C3 won rule 3; C4 detects hi on every Hinglish clip within 1.0 pp of C3", []
        return m, "C3 won rule 3 but language=hi cannot be the global default", \
            ["C3 (language=hi) beats the default: consider pinning hi per recording or globally (STT-03)"]
    if "C4" in q:
        return "C4", "C4 won rule 3", []
    return m, "no challenger beat the default by the rule-3 margin", []


def english_guard(default, wer_en):
    """Default's pooled English WER_strict must be <= C4's + 2.0 pp (inclusive)."""
    return wer_en[default] <= wer_en["C4"] + 2 * PP


def speaker_guard(default, spk):
    best = max(v for v in spk.values() if v is not None)
    return spk[default] is not None and spk[default] >= best - 3 * PP


def script_policy(hc, ec):
    """D-12 on the default config; 90% is inclusive."""
    if hc is None or ec is None:
        return None
    bar = Fraction(9, 10)
    if hc >= bar and ec >= bar:
        return "P1 codemix (Hindi in Devanagari, English in Latin, as emitted)"
    if hc >= bar:
        return "P2 Devanagari-dominant, as emitted"
    if ec >= bar:
        return "P3 romanised, as emitted"
    return None


def strength(n_clips):
    return "FULL" if n_clips >= 6 else "WEAKER"


# ---------------------------------------------------------------- score

def verify_lock(golden, paths, code):
    lock = golden / "refs.lock"
    if lock.read_text(encoding="utf-8") != lock_text(golden, paths):
        raise Fail(code, "REFS-LOCK MISMATCH: a reference differs from refs.lock")


def read_ledger(golden):
    p = golden / "cache" / "ledger.jsonl"
    if not p.is_file():
        return []
    return [json.loads(ln) for ln in p.read_text(encoding="utf-8").splitlines() if ln.strip()]


def long_lines(golden, g):
    """PROCESSING-TIME and TOKENS-PER-HOUR lines, and whether both measurements are complete."""
    lg = g.get("long")
    if not lg or not (golden / lg["file"]).is_file():
        return ["PROCESSING-TIME: MEASUREMENT UNAVAILABLE — no long file in golden.json",
                "TOKENS-PER-HOUR: MEASUREMENT UNAVAILABLE — no long file in golden.json"], False
    d = golden / "cache" / sha256_file(golden / lg["file"])
    out, durations = [], {}
    for c in CLIP_CONFIGS:
        q = query(c, keyterms=read_keyterms(golden))
        p, mp = cache_file(golden, d.name, c, q), cache_file(golden, d.name, c, q, ".meta.json")
        if p.is_file() and mp.is_file():
            meta = json.loads(mp.read_text(encoding="utf-8"))
            durations[c] = Fraction(str(json.loads(p.read_text(encoding="utf-8"))["metadata"]["duration"]))
            out.append(f"PROCESSING-TIME {c}: {meta['wall_s']} s wall for {num(durations[c], 1)} s audio")
    if not out:
        out.append("PROCESSING-TIME: MEASUREMENT UNAVAILABLE — no long-file cache (run transcribe --long)")
    tok, complete_cfgs = [], 0
    for c in sorted(durations):
        rows = []
        for m in MODELS:
            for lay in ("S1", "S2"):
                tp, bp = d / f"tokens-{m}-{lay}-{c}.json", d / f"tokens-{m}-{lay}-baseline.json"
                if tp.is_file() and bp.is_file():
                    n = json.loads(tp.read_text())["input_tokens"] - json.loads(bp.read_text())["input_tokens"]
                    rows.append(f"TOKENS-PER-HOUR {m} {lay} {c}: {round(n * 3600 / durations[c])}")
        complete_cfgs += len(rows) == 2 * len(MODELS)
        tok += rows
    if complete_cfgs < 2:
        tok.append("TOKENS-PER-HOUR: MEASUREMENT UNAVAILABLE — token caches for 2 long-file configs "
                   "(run transcribe --long, then tokens)")
    return out + tok, bool(durations) and complete_cfgs >= 2


MODELS = ("claude-opus-5-5", "claude-sonnet-5-5", "claude-haiku-5-5")


def score(golden):
    g = load_golden(golden)
    paths = ref_paths(g)
    missing = [p for p in paths if not (golden / p).is_file()]
    missing += [c["file"] for c in g["clips"] if not (golden / c["file"]).is_file()]
    if not (golden / "refs.lock").is_file():
        missing.append("refs.lock")
    kt = read_keyterms(golden)
    caches = {}
    for c in g["clips"]:
        if not (golden / c["file"]).is_file():
            continue
        sha = sha256_file(golden / c["file"])
        for cfg in CLIP_CONFIGS:
            p = cache_file(golden, sha, cfg, query(cfg, keyterms=kt))
            if p.is_file():
                caches[c["id"], cfg] = p
            elif cfg in DECISION_CONFIGS:
                missing.append(rel(golden, p))
    if missing:
        raise Fail(2, "\n".join(f"MISSING: {m}" for m in sorted(set(missing))))
    verify_lock(golden, paths, 2)
    configs = [c for c in CLIP_CONFIGS if all((clip["id"], c) in caches for clip in g["clips"])]

    rows, c4_hi_all = {}, True
    for clip in g["clips"]:
        ref = words(read_ref(golden, f"refs/{clip['id']}.txt"))
        for cfg in configs:
            resp = json.loads(caches[clip["id"], cfg].read_text(encoding="utf-8"))
            r = clip_metrics(ref, words(hyp_words(resp)))
            r["d_speakers"] = abs(r["hyp_speakers"] - clip["speakers"])
            rows[clip["id"], cfg] = r
            if cfg == "C4" and clip["class"] == "hinglish":
                c4_hi_all &= resp["results"]["channels"][0].get("detected_language") == "hi"

    dec = [c["id"] for c in g["clips"] if c["class"] != "en"]
    en = [c["id"] for c in g["clips"] if c["class"] == "en"]
    allc = [c["id"] for c in g["clips"]]
    sel = lambda ids, cfg: [rows[i, cfg] for i in ids]
    wer = {c: pooled(sel(dec, c), "err_skel", "n_skel") for c in configs}
    cer = {c: pooled(sel(dec, c), "err_cer", "n_cer") for c in configs}
    spk = {c: pooled(sel(allc, c), "spk_agree", "spk_pairs") for c in configs}
    wer_en = {c: pooled(sel(en, c), "err_strict", "n_strict") for c in configs}
    per_clip = {i: {c: Fraction(rows[i, c]["err_skel"], rows[i, c]["n_skel"]) for c in DECISION_CONFIGS}
                for i in dec}
    default, note, esc = decide(wer, cer, spk, per_clip, c4_hi_all)

    cls = {c["id"]: c["class"] for c in g["clips"]}
    out = [f"BASIS: {g.get('basis', 'unspecified')}", "",
           "| clip | class | config | WER_strict | WER_skel | CER_skel | SpkAcc | dSpk | Hc | Ec |",
           "|---|---|---|---|---|---|---|---|---|---|"]
    for (i, c), r in sorted(rows.items()):
        out.append(f"| {i} | {cls[i]} | {c} | {pct(Fraction(r['err_strict'], r['n_strict']))} | "
                   f"{pct(Fraction(r['err_skel'], r['n_skel']))} | {pct(Fraction(r['err_cer'], r['n_cer']))} | "
                   f"{pct(pooled([r], 'spk_agree', 'spk_pairs'))} | {r['d_speakers']} | "
                   f"{pct(share([r], 'hc'))} | {pct(share([r], 'ec'))} |")
    for name, ids in (("POOLED decision", dec), ("POOLED en", en)):
        for c in configs:
            rs = sel(ids, c)
            out.append(f"| {name} | - | {c} | {pct(pooled(rs, 'err_strict', 'n_strict'))} | "
                       f"{pct(pooled(rs, 'err_skel', 'n_skel'))} | {pct(pooled(rs, 'err_cer', 'n_cer'))} | "
                       f"{pct(pooled(rs, 'spk_agree', 'spk_pairs'))} | {sum(r['d_speakers'] for r in rs)} | "
                       f"{pct(share(rs, 'hc'))} | {pct(share(rs, 'ec'))} |")
    out.append("")
    q = query(default, keyterms=kt)
    out.append(f"DEFAULT-MODE: {default} ({q}) — {note}")
    pol = script_policy(share(sel(dec, default), "hc"), share(sel(dec, default), "ec"))
    hc, ec = share(sel(dec, default), "hc"), share(sel(dec, default), "ec")
    out.append(f"SCRIPT-POLICY: {pol or 'NONE — operator decides'} (Hc {pct(hc)}%, Ec {pct(ec)}%)")
    if not pol:
        esc.append("script policy unclear: Hc or Ec below 90% on both sides, or not measurable")
    eg = english_guard(default, wer_en)
    out.append(f"ENGLISH-GUARD: {'PASS' if eg else 'FAIL'} ({default} {pct(wer_en[default])}% vs "
               f"C4 {pct(wer_en['C4'])}% + 2.00 pp, WER_strict pooled on en clips)")
    if not eg:
        esc.append("English guard failed: the default regresses English by more than 2.0 pp")
    sg = speaker_guard(default, spk)
    out.append(f"SPEAKER-GUARD: {'PASS' if sg else 'FLAG'} ({default} {pct(spk[default])}% vs best "
               f"{pct(max(v for v in spk.values() if v is not None))}% - 3.00 pp)")
    if not sg:
        esc.append("speaker guard flagged: the default's speaker accuracy is more than 3.0 pp below the best")
    out.append(f"DECISION-STRENGTH: {strength(len(allc))} ({len(allc)} clips)")
    lines, long_ok = long_lines(golden, g)
    out += lines
    ledger = read_ledger(golden)
    for c in sorted({e["config"] for e in ledger}):
        es = [e for e in ledger if e["config"] == c]
        usd = sum(Fraction(e["list_usd"]) for e in es)
        hours = sum(Fraction(str(e["duration_s"])) for e in es) / 3600
        out.append(f"COST-PER-AUDIO-HOUR {c}: {num(usd / hours, 4)} (list price, from the ledger)")
    if not ledger:
        out.append("COST-PER-AUDIO-HOUR: MEASUREMENT UNAVAILABLE — empty ledger")
    out.append(f"LEDGER-TOTAL-USD (LIST-PRICE ESTIMATE): {num(sum(Fraction(e['list_usd']) for e in ledger), 4)}")
    if esc:
        out.append("ESCALATE: " + "; ".join(esc))
    cov_lines, cov_ok = coverage_lines(golden, g)
    out += cov_lines
    out.append(f"COMPLETE: {'yes' if long_ok and cov_ok else 'no'}")

    res = golden / "results"
    res.mkdir(exist_ok=True)
    stamp = datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%S%fZ")
    (res / f"{stamp}.json").write_text(json.dumps(
        {"default": default, "rows": {f"{i}/{c}": {k: v for k, v in r.items()} for (i, c), r in rows.items()},
         "lines": out}, ensure_ascii=False, indent=1), encoding="utf-8")
    return out


def coverage_lines(golden, g):
    """Task 2 fills this in; without coverage in golden.json there is nothing to print."""
    return [], "coverage" not in g


# ---------------------------------------------------------------- CLI

def main(argv=None):
    ap = argparse.ArgumentParser(prog="eval.py", description=__doc__.splitlines()[0])
    sub = ap.add_subparsers(dest="cmd", required=True)
    default_dir = os.environ.get("HOLO_GOLDEN_DIR") or str(Path.home() / "HoloGolden")
    for name in ("transcribe", "score", "tokens"):
        sp = sub.add_parser(name)
        sp.add_argument("--golden", default=default_dir)
        if name in ("transcribe", "tokens"):
            sp.add_argument("--configs", required=True)
        if name == "transcribe":
            sp.add_argument("--long", action="store_true")
            sp.add_argument("--refresh")
    a = ap.parse_args(argv)
    golden = Path(a.golden).expanduser()
    try:
        if a.cmd == "score":
            print("\n".join(score(golden)))
        else:
            raise Fail(2, f"{a.cmd}: not implemented yet")
    except Fail as e:
        print(str(e), file=sys.stderr)
        return e.code
    return 0


if __name__ == "__main__":
    sys.exit(main())
