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
import getpass
import re
import subprocess
import sys
import time
import unicodedata
import urllib.error
import urllib.request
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
LISTEN_URL = "https://api.deepgram.com/v1/listen"
COUNT_URL = "https://api.anthropic.com/v1/messages/count_tokens"
ANTHROPIC_VERSION = "2026-10-21"
RATE = Fraction("0.0052")  # USD per audio minute, Nova-3 multilingual list price (upper bound)
KEYTERM_RATE = Fraction("0.0013")
OPENER = None  # tests inject a fake; None means urllib.request.urlopen, looked up at call time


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


def cov_norm(text):
    """Coverage normalisation (C-06; never skel()): S<n> prefixes dropped, NFC, casefold, P* removed."""
    text = unicodedata.normalize("NFC", re.sub(r"(?m)^S\d+: ", "", text)).casefold()
    return " ".join("".join(ch for ch in text if not unicodedata.category(ch).startswith("P")).split())


def coverage_lines(golden, g):
    """Informational per-language block (D-34). The decision code never reads it."""
    cov = g.get("coverage")
    if not cov:
        return [], True
    rows, complete = [], True
    for it in cov["items"]:
        sha = sha256_file(golden / it["file"]) if (golden / it["file"]).is_file() else None
        ref = cov_norm((golden / f"coverage/{it['id']}.txt").read_text(encoding="utf-8"))
        for cfg in ("L", "M") if it.get("multi") else ("L",):
            q = query(cfg, lang=it["lang"])
            head = f"COVERAGE {it['lang']} {cfg}"
            hit = sha and cache_file(golden, sha, cfg, q)
            bad = sha and cache_file(golden, sha, cfg, q, ".error.json")
            if hit and hit.is_file():
                resp = json.loads(hit.read_text(encoding="utf-8"))
                hyp = cov_norm(resp["results"]["channels"][0]["alternatives"][0].get("transcript", ""))
                if it["metric"] == "cer":
                    e, n = char_counts(ref.replace(" ", ""), hyp.replace(" ", ""))
                else:
                    e, n, _ = counts(ref.split(), hyp.split())
                line = f"{head} {it['metric'].upper()} {pct(Fraction(e, n))} n={n}"
            elif bad and bad.is_file():
                line = f"{head} ERROR {json.loads(bad.read_text(encoding='utf-8'))['status']}"
            else:
                complete = False
                line = f"{head} MEASUREMENT UNAVAILABLE — no cached result (run transcribe --configs {cfg})"
            rows.append((it["lang"], cfg, line))
    untested = cov.get("untested", [])
    return (["COVERAGE (informational, never part of the decision, D-34)"] + [r[2] for r in sorted(rows)]
            + [f"COVERAGE-UNTESTED ({len(untested)}): {' '.join(untested)} — no free gold source"]), complete


# ---------------------------------------------------------------- network (transcribe, tokens only)

def read_key(svc):
    """The only key source: the macOS Keychain, read inside the process (C-08). Never printed."""
    r = subprocess.run(["security", "find-generic-password", "-s", svc, "-a", getpass.getuser(), "-w"],
                       capture_output=True, text=True)
    if r.returncode != 0 or not r.stdout.strip():
        raise Fail(2, f"MISSING: Keychain item {svc} (operator: security add-generic-password -s {svc} -a \"$USER\" -w)")
    return r.stdout.strip()


def duration_s(path):
    r = subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", str(path)],
                       capture_output=True, text=True)
    if r.returncode != 0 or not r.stdout.strip():
        raise Fail(2, f"ffprobe could not read the duration of {path.name}")
    return Fraction(r.stdout.strip())


def http(req, timeout):
    """(status, body bytes). HTTP errors come back as a status; network failures exit 1."""
    opener = OPENER or urllib.request.urlopen
    try:
        with opener(req, timeout=timeout) as r:
            return getattr(r, "status", 200), r.read()
    except urllib.error.HTTPError as e:
        return e.code, e.read()
    except (urllib.error.URLError, TimeoutError, OSError) as e:
        raise Fail(1, f"NETWORK: {type(e).__name__}")


def scrub(body, key):
    text = body.decode("utf-8", "replace") if isinstance(body, bytes) else body
    if key:
        text = text.replace(key, "<key>")
    return re.sub(r"(Token|Bearer) \S+", r"\1 <redacted>", text)[:2000]


def write_atomic(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_name(path.name + ".tmp")
    tmp.write_bytes(data)
    os.replace(tmp, path)


CTYPE = {".wav": "audio/wav", ".mp3": "audio/mpeg", ".flac": "audio/flac", ".ogg": "audio/ogg",
         ".opus": "audio/ogg", ".m4a": "audio/mp4"}


def jobs(golden, g, configs, long):
    """(item id, audio path relative to DIR, config, canonical query). C1-C5 run on clips (or the
    long file with --long); L runs on every coverage item and M on items with multi: true."""
    kt, out = read_keyterms(golden), []
    for cfg in configs:
        if cfg in ("L", "M"):
            for it in g.get("coverage", {}).get("items", []):
                if cfg == "L" or it.get("multi"):
                    out.append((it["id"], it["file"], cfg, query(cfg, lang=it["lang"])))
        elif long:
            if not g.get("long"):
                raise Fail(2, "MISSING: golden.json has no long item")
            out.append((g["long"]["id"], g["long"]["file"], cfg, query(cfg, keyterms=kt)))
        else:
            out += [(c["id"], c["file"], cfg, query(cfg, keyterms=kt)) for c in g["clips"]]
    return out


def freeze_refs(golden, g):
    """Every reference must exist; refs.lock is written when absent and verified otherwise (D-08)."""
    paths = ref_paths(g)
    missing = [p for p in paths if not (golden / p).is_file()]
    if missing:
        raise Fail(3, "REFS-NOT-FROZEN: missing " + ", ".join(missing) + "; nothing sent")
    if (golden / "refs.lock").is_file():
        verify_lock(golden, paths, 3)
        print(f"REFS-LOCK verified {len(paths)}")
    else:
        write_atomic(golden / "refs.lock", lock_text(golden, paths).encode())
        print(f"REFS-LOCK written {len(paths)}")


def transcribe(golden, configs, long, refresh):
    g = load_golden(golden)
    bad = [c for c in configs if c not in CLIP_CONFIGS + ("L", "M")]
    if bad:
        raise Fail(2, f"unknown config(s): {', '.join(bad)}")
    kt = read_keyterms(golden)
    if "C5" in configs and len(kt) < 5:
        raise Fail(2, f"keyterms.txt has {len(kt)} non-empty lines; C5 needs at least 5")
    todo = jobs(golden, g, configs, long)
    missing = sorted({p for _, p, _, _ in todo if not (golden / p).is_file()})
    if missing:
        raise Fail(2, "\n".join(f"MISSING: {p}" for p in missing))
    freeze_refs(golden, g)
    cap = Fraction(os.environ.get("MARKORA_STT_CAP_USD") or "5.00")
    key = None
    for item, path, cfg, q in todo:
        audio = golden / path
        sha = sha256_file(audio)
        out, meta_p, err_p = (cache_file(golden, sha, cfg, q, s) for s in (".json", ".meta.json", ".error.json"))
        if (out.is_file() or err_p.is_file()) and refresh != cfg:
            print(f"CACHED {item} {cfg}")
            continue
        secs = duration_s(audio)
        projected = secs / 60 * (RATE + (KEYTERM_RATE if cfg == "C5" else 0))
        total = sum((Fraction(e["list_usd"]) for e in read_ledger(golden)), Fraction(0))
        if total + projected > cap:
            raise Fail(4, f"CAP: ledger {num(total, 4)} + projected {num(projected, 4)} USD > MARKORA_STT_CAP_USD "
                          f"{num(cap, 2)}; {item} {cfg} not sent")
        key = key or read_key("markora-deepgram")
        req = urllib.request.Request(f"{LISTEN_URL}?{q}", data=audio.read_bytes(), method="POST", headers={
            "Authorization": f"Token {key}", "Content-Type": CTYPE.get(audio.suffix.lower(), "application/octet-stream")})
        t0 = time.monotonic()
        status, body = http(req, 900)
        wall = time.monotonic() - t0
        if status == 200:
            md = json.loads(body).get("metadata", {})
            write_atomic(out, body)
            write_atomic(meta_p, json.dumps({
                "config": cfg, "query": q, "utc": datetime.now(timezone.utc).isoformat(), "status": status,
                "wall_s": f"{wall:.1f}", "audio_duration_s": str(md.get("duration")),
                "diarize_info": md.get("diarize_info"), "model_info": md.get("model_info"),
                "request_id": md.get("request_id"), "projected_list_usd": str(projected)}, indent=1).encode())
            with open(golden / "cache" / "ledger.jsonl", "a", encoding="utf-8") as f:
                f.write(json.dumps({"utc": datetime.now(timezone.utc).isoformat(), "item": item, "config": cfg,
                                    "duration_s": str(secs), "list_usd": str(projected)}) + "\n")
            print(f"OK {item} {cfg} audio_s={num(secs, 1)} wall_s={wall:.1f} list_usd={num(projected, 4)}")
        elif cfg in ("L", "M") and status in (400, 422):
            write_atomic(err_p, json.dumps({"status": status, "body": scrub(body, key)}).encode())
            print(f"REFUSED {item} {cfg} HTTP {status} (recorded as a coverage result)")
        else:
            print(f"HTTP {status} {item} {cfg}: {scrub(body, key)}")
            raise Fail(1, f"HTTP {status} on {item} {cfg}; nothing written")


# ---------------------------------------------------------------- tokens (D-13)

def hms(t):
    t = int(t)
    return f"{t // 3600:02d}:{t % 3600 // 60:02d}:{t % 60:02d}"


def s1_text(resp):
    return "\n".join(f"[{hms(u['start'])}] S{u['speaker']}: {u['transcript']}" for u in resp["results"]["utterances"])


# ponytail: the empty-transcript baseline is a one-utterance placeholder, since an empty text block is rejected.
BASELINE = {"results": {"utterances": [{"start": 0, "end": 0, "speaker": 0, "transcript": "."}]}}


def token_body(model, layout, resp):
    """count_tokens body: S1 one text block of lines, S2 a citations document; resp None = baseline."""
    resp = resp or BASELINE
    if layout == "S1":
        block = {"type": "text", "text": s1_text(resp)}
    else:
        block = {"type": "document", "citations": {"enabled": True}, "source": {"type": "content", "content": [
            {"type": "text", "text": f"[u{i} {hms(u['start'])}-{hms(u['end'])} S{u['speaker']}] {u['transcript']}"}
            for i, u in enumerate(resp["results"]["utterances"])]}}
    return {"model": model, "messages": [{"role": "user", "content": [block, {"type": "text", "text": "Summarize."}]}]}


def tokens(golden, configs):
    g = load_golden(golden)
    lg = g.get("long")
    if not lg or not (golden / lg["file"]).is_file():
        raise Fail(2, "MISSING: long file (golden.json long)")
    sha = sha256_file(golden / lg["file"])
    kt, resp, missing = read_keyterms(golden), {}, []
    for c in configs:
        p = cache_file(golden, sha, c, query(c, keyterms=kt))
        if p.is_file():
            resp[c] = json.loads(p.read_text(encoding="utf-8"))
        else:
            missing.append(rel(golden, p))
    if missing:
        raise Fail(2, "\n".join(f"MISSING: {m} (run transcribe --long first)" for m in missing))
    key = None
    for m in MODELS:
        for lay in ("S1", "S2"):
            for c in list(configs) + ["baseline"]:
                p = golden / "cache" / sha / f"tokens-{m}-{lay}-{c}.json"
                if p.is_file():
                    continue
                key = key or read_key("markora-anthropic")
                req = urllib.request.Request(COUNT_URL, method="POST", data=json.dumps(
                    token_body(m, lay, resp.get(c)), ensure_ascii=False).encode(), headers={
                    "x-api-key": key, "anthropic-version": ANTHROPIC_VERSION, "content-type": "application/json"})
                status, body = http(req, 120)
                if status != 200:
                    print(f"HTTP {status} tokens {m} {lay} {c}: {scrub(body, key)}")
                    raise Fail(1, f"HTTP {status} on count_tokens; nothing written")
                write_atomic(p, body)
                print(f"TOKENS {m} {lay} {c}: {json.loads(body)['input_tokens']}")


# ---------------------------------------------------------------- CLI

def parser():
    ap = argparse.ArgumentParser(prog="eval.py", description=__doc__.splitlines()[0])
    sub = ap.add_subparsers(dest="cmd", required=True)
    default_dir = os.environ.get("MARKORA_GOLDEN_DIR") or str(Path.home() / "MarkoraGolden")
    for name in ("transcribe", "score", "tokens"):
        sp = sub.add_parser(name)
        sp.add_argument("--golden", default=default_dir)
        if name in ("transcribe", "tokens"):
            sp.add_argument("--configs", required=True)
        if name == "transcribe":
            sp.add_argument("--long", action="store_true")
            sp.add_argument("--refresh")
    return ap


def main(argv=None):
    a = parser().parse_args(argv)
    golden = Path(a.golden).expanduser()
    try:
        if a.cmd == "score":
            print("\n".join(score(golden)))
        elif a.cmd == "transcribe":
            transcribe(golden, a.configs.split(","), a.long, a.refresh)
        else:
            tokens(golden, a.configs.split(","))
    except Fail as e:
        print(str(e), file=sys.stderr)
        return e.code
    return 0


if __name__ == "__main__":
    sys.exit(main())
