"""Build the public golden dir from public-manifest.json (C-10; D-07, D-08, D-34, D-35).

python3 -I tools/stt-eval/fetch_public.py --golden DIR [--manifest tools/stt-eval/public-manifest.json]
Exit 0 ok, 1 network/HTTP failure after retries, 2 usage or missing tool, 3 integrity.
Stdlib only, plus the ffmpeg binary for format conversion.
"""
import argparse
import array
import hashlib
import json
import math
import re
import shutil
import subprocess
import sys
import tarfile
import tempfile
import time
import urllib.error
import urllib.request
import wave
from pathlib import Path

SR = 16000
UA = "public-dataset-fetch/1"
OPENER = None          # injectable; None = urllib.request.urlopen
SLEEP = time.sleep     # injectable
BACKOFF = (10, 30)
DIAR, MUCS, AMI, FLEURS = ("sarvamai/indic-diarbench", "dianavdavidson/MUCS-Hinglish",
                           "edinburghcstr/ami", "google/fleurs")
FILLERS = {"हम्म", "अ", "अं", "उम्म", "hmm", "um", "uh"}
CER_BASES = {"zh", "ja", "th", "lo", "km", "my"}
MAX_MEMBER = 10 * 1024 * 1024
MEMBER_RE = re.compile(r"^test/[0-9]+\.wav$")
GLOSS_RE = re.compile(r"[^\s()]+\s?\(([^()]*)\)")
TAG_RE = re.compile(r"\[[^\]]*\]")
STATE = {"bytes": 0}


class Fail(Exception):
    def __init__(self, code, msg, transient=False):
        super().__init__(msg)
        self.code, self.transient = code, transient


def _convert(src, dst):
    subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-i", str(src), "-ac", "1", "-ar", "16000",
                    "-c:a", "pcm_s16le", str(dst)], check=True)


CONVERT = _convert     # injectable (tests pass a PCM16 copy)


# ---------------------------------------------------------------- converters (pure)

def clean(text):
    """Rule 2: tags, danda and filler tokens removed; whitespace collapsed."""
    text = TAG_RE.sub(" ", text).replace("।", " ")
    return " ".join(w for w in text.split() if w not in FILLERS)


def turns(segs):
    """Rule 6: segs = [(start, end, speaker, text)] -> `S<n>: ` lines, speakers by first appearance."""
    out, ids, last = [], {}, None
    for s in sorted(segs, key=lambda x: (x[0], x[1], str(x[2]))):
        if not s[3]:
            continue
        n = ids.setdefault(s[2], len(ids) + 1)
        if n == last:
            out[-1] += " " + s[3]
        else:
            out.append(f"S{n}: {s[3]}")
        last = n
    return out


def diarbench_lines(segs, end_s=None):
    """Rules 1, 2, 6, 7 over a row's annotated_transcript."""
    keep = []
    for s in segs:
        st, en = float(s["start_time"]), float(s["end_time"])
        if end_s is not None:
            if st >= end_s:
                continue
            if en > end_s:
                raise Fail(3, f"segment {st}-{en} crosses end_s {end_s}")
        keep.append((st, en, s["speaker_id"], clean(GLOSS_RE.sub(r"\1", s["transcript"]))))
    return turns(keep)


def rec_of(row):
    return row["segment_id"].split("_")[1]


def mucs_take(rows, dur, min_s=290, floor_s=240):
    """Rows in order while the recording is the first row's, until >= min_s; < floor_s exits 3."""
    taken, total = [], 0.0
    for r in rows:
        if rec_of(r) != rec_of(rows[0]):
            break
        taken.append(r)
        total += dur(r)
        if total >= min_s:
            return taken
    if total < floor_s:
        raise Fail(3, f"MUCS recording ends at {total:.1f} s (< {floor_s} s)")
    return taken


def mucs_lines(taken):
    """Rule 3: text as given, segment_part order, one S1 line."""
    text = " ".join(t for t in (clean(r["transcript"]) for r in sorted(taken, key=lambda r: r["segment_part"])) if t)
    return [f"S1: {text}"] if text else []


def ami_lines(rows, meeting, start_s, end_s):
    """Rule 4: in-window utterances by (begin, end, speaker), lowercased then rule 2."""
    taken = sorted((r for r in rows if r["meeting_id"] == meeting and r["begin_time"] >= start_s
                    and r["end_time"] <= end_s), key=lambda r: (r["begin_time"], r["end_time"], r["speaker_id"]))
    return turns([(r["begin_time"], r["end_time"], r["speaker_id"], clean(r["text"].lower())) for r in taken]), taken


def tsv_map(tsv):
    rows = [ln.split("\t") for ln in tsv.decode("utf-8").splitlines() if ln.strip()]
    return {r[1]: r[3] for r in rows if len(r) >= 4}


def fleurs_line(tsv, names):
    """Rule 5: the 4th TSV column verbatim, archive order, one S1 line."""
    m = tsv_map(tsv)
    if any(n not in m for n in names):
        raise Fail(3, "FLEURS member not listed in test.tsv")
    return "S1: " + " ".join(m[n] for n in names)


def tar_members(fileobj, listed):
    """First 2 regular `test/<n>.wav` members <= 10 MB listed in test.tsv, as extractfile() bytes."""
    got = []
    with tarfile.open(fileobj=fileobj, mode="r|gz") as tf:
        for i, ti in enumerate(tf):
            if i >= 20:
                break
            if ti.isfile() and MEMBER_RE.match(ti.name) and ti.size <= MAX_MEMBER and ti.name[5:] in listed:
                got.append((ti.name, tf.extractfile(ti).read()))
                if len(got) == 2:
                    return got
    raise Fail(3, f"only {len(got)} usable FLEURS members in the first 20")


def metric(lang):
    return "cer" if lang.split("-")[0] in CER_BASES else "wer"


def untested(m, covered):
    bases = {c.split("-")[0] for c in covered}
    return [b for b in m["deepgram_languages"]["base"] if b not in bases]


# ---------------------------------------------------------------- audio (stdlib wave/array)

def read_pcm(path):
    with wave.open(str(path), "rb") as w:
        if (w.getnchannels(), w.getsampwidth(), w.getframerate()) != (1, 2, SR):
            raise Fail(3, "converted audio is not PCM16 16 kHz mono")
        return array.array("h", w.readframes(w.getnframes()))


def write_pcm(path, frames):
    tmp = Path(str(path) + ".tmp")
    with wave.open(str(tmp), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes(frames.tobytes())
    tmp.replace(path)


def join_wavs(paths, out, gap_frames=0):
    frames = array.array("h")
    for k, p in enumerate(paths):
        if k:
            frames.extend(array.array("h", bytes(2 * gap_frames)))
        frames.extend(read_pcm(p))
    write_pcm(out, frames)


def conv(raw, tmp):
    """Convert one raw file to PCM16 16 kHz mono under tmp; returns the WAV path."""
    dst = Path(tmp, raw.name + ".wav")
    dst.unlink(missing_ok=True)
    CONVERT(raw, dst)
    return dst


def pcm(raw, tmp):
    return read_pcm(conv(raw, tmp))


def mix(raws, offsets_s, length_s, tmp):
    buf = [0] * int(round(length_s * SR))
    for raw, off in zip(raws, offsets_s):
        o = int(round(off * SR))
        for i, v in enumerate(pcm(raw, tmp)):
            if 0 <= o + i < len(buf):
                buf[o + i] += v
    return array.array("h", (max(-32768, min(32767, v)) for v in buf))


# ---------------------------------------------------------------- HTTP

def http(url, stream=False):
    """GET with 3 tries on 5xx/timeout. Derived URLs are never printed; errors name the host only."""
    if not url.startswith("https://"):
        raise Fail(3, "refusing a non-https URL")
    host = url.split("/")[2]
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    for k in range(3):
        try:
            r = (OPENER or urllib.request.urlopen)(req, timeout=120)
            if stream:
                return Counted(r)
            body = r.read()
            STATE["bytes"] += len(body)
            return body
        except urllib.error.HTTPError as e:
            if e.code < 500:
                raise Fail(1, f"HTTP {e.code} from {host}")
            why = f"HTTP {e.code}"
        except (TimeoutError, urllib.error.URLError) as e:
            why = f"network error ({type(e).__name__})"
        if k < 2:
            SLEEP(BACKOFF[k])
    raise Fail(1, f"{why} from {host} after 3 tries", transient=True)


class Counted:
    def __init__(self, f):
        self.f = f

    def read(self, n=-1):
        b = self.f.read(n)
        STATE["bytes"] += len(b)
        return b


# ---------------------------------------------------------------- TOFU parts

def sha(b):
    return hashlib.sha256(b).hexdigest()


class Part:
    """raw/<id>.<name>.<n>; sha256 over the concatenation in index order (C-10)."""

    def __init__(self, raw, iid, name, entry):
        self.raw, self.iid, self.name, self.entry = raw, iid, name, entry

    def files(self):
        out = []
        while (p := self.raw / f"{self.iid}.{self.name}.{len(out)}").is_file():
            out.append(p)
        return out

    def digest(self):
        h = hashlib.sha256()
        for p in self.files():
            h.update(p.read_bytes())
        return h.hexdigest()

    def ok(self):
        return bool(self.entry["sha256"]) and bool(self.files()) and self.digest() == self.entry["sha256"]

    def reset(self):
        for p in self.raw.glob(f"{self.iid}.{self.name}.*"):
            p.unlink()
        self.n = 0

    def add(self, b):
        p = self.raw / f"{self.iid}.{self.name}.{self.n}"
        p.write_bytes(b)
        self.n += 1
        return p

    def finalize(self):
        d = self.digest()
        if self.entry["sha256"] is None:
            self.entry["sha256"] = d
            return True
        if d != self.entry["sha256"]:
            self.reset()
            raise Fail(3, f"{self.iid}: {self.name} sha256 differs from the manifest")
        return False


def page_text(page):
    return json.dumps([{k: v for k, v in r["row"].items() if k != "audio"} for r in page["rows"]],
                      sort_keys=True, ensure_ascii=False).encode()


def src_of(row):
    return row["audio"][0]["src"]


# ---------------------------------------------------------------- one item

def is_rows(url):
    return url.startswith("https://datasets-server.huggingface.co/rows?")


def process(it, golden, tmp):
    """-> (output wav, ref lines, route, fetched?, reconstructed utterances, audio sha256, manifest dirty?)"""
    raw, iid, ds, sel = golden / "raw", it["id"], it["dataset"], it["select"]
    parts = {k: Part(raw, iid, k, v) for k, v in it["parts"].items()}
    text, audio, rec = parts["text"], parts["audio"], parts.get("audio_reconstructed")
    if rec and audio.entry["sha256"] and rec.entry["sha256"]:
        raise Fail(3, f"{iid}: both audio and audio_reconstructed are filled")
    use_rec = bool(rec and rec.entry["sha256"])
    chosen = rec if use_rec else audio
    before = STATE["bytes"]
    fresh = None  # full rows (with signed audio URLs) when fetched this run
    text_ok = text.ok()
    if not (text_ok and chosen.ok()):
        text.reset()
        if ds == FLEURS:
            text.add(http(it["urls"][0]))
        else:
            fresh = []
            for u in (u for u in it["urls"] if is_rows(u)):
                pg = json.loads(http(u))
                fresh.append([r["row"] for r in pg["rows"]])
                text.add(page_text(pg))
        dirty = text.finalize()
    else:
        dirty = False
    tblobs = [p.read_bytes() for p in text.files()]
    rows = [] if ds == FLEURS else [r for b in tblobs for r in json.loads(b)]
    full = [r for pg in fresh for r in pg] if fresh is not None else None
    exp = it.get("expect") or {}
    for key in ("num_speakers", "duration_seconds"):
        if key in exp and [r[key] for r in rows] != exp[key]:
            raise Fail(3, f"{iid}: {key} differs from the manifest's expect")
    out = golden / ("coverage" if it["role"] == "coverage" else "audio") / f"{iid}.wav"
    need = not chosen.ok()
    route, n_rec = ("reconstructed" if use_rec else "direct"), 0

    if ds == DIAR:
        lines = [] if it["role"] == "long" else diarbench_lines(rows[0]["annotated_transcript"], sel.get("end_s"))
        if need:
            audio.reset()
            for r in full:
                audio.add(http(src_of(r)))
            dirty |= audio.finalize()
        frames = array.array("h")
        for p in audio.files():
            frames.extend(pcm(p, tmp))
        if sel.get("end_s") is not None:
            frames = frames[:int(round(sel["end_s"] * SR))]
        write_pcm(out, frames)
    elif ds == MUCS:
        if need:
            audio.reset()

            def dur(r):
                return len(pcm(audio.add(http(src_of(full[rows.index(r)]))), tmp)) / SR
        else:
            have = iter(audio.files())

            def dur(r):
                p = next(have, None)
                if p is None:
                    raise Fail(3, f"{iid}: raw audio parts end early")
                return len(pcm(p, tmp)) / SR
        taken = mucs_take(rows, dur, sel.get("min_s", 290), sel.get("floor_s", 240))
        if need:
            dirty |= audio.finalize()
        lines = mucs_lines(taken)
        files = audio.files()[:len(taken)]
        order = sorted(range(len(taken)), key=lambda k: taken[k]["segment_part"])
        join_wavs([conv(files[k], tmp) for k in order], out)
    elif ds == AMI:
        lines, taken = ami_lines(rows, sel["meeting"], sel["start_s"], sel["end_s"])
        if need and not use_rec:
            audio.reset()
            try:
                audio.add(http(it["urls"][-1]))
                dirty |= audio.finalize()
                need = False
            except Fail as e:
                if not e.transient or audio.entry["sha256"]:  # a filled audio part never reconstructs
                    raise
                audio.reset()
                use_rec, chosen, route = True, rec, "reconstructed"
                need = not rec.ok()
        if use_rec:
            if need:
                _, ftaken = ami_lines(full, sel["meeting"], sel["start_s"], sel["end_s"])
                rec.reset()
                for r in ftaken:
                    rec.add(http(src_of(r)))
                dirty |= rec.finalize()
            n_rec = len(taken)
            write_pcm(out, mix(rec.files(), [r["begin_time"] - sel["start_s"] for r in taken],
                               sel["end_s"] - sel["start_s"], tmp))
        else:
            f = pcm(audio.files()[0], tmp)
            write_pcm(out, f[int(round(sel["start_s"] * SR)):int(round(sel["end_s"] * SR))])
    elif ds == FLEURS:
        tsv = tblobs[0]
        if need:
            audio.reset()
            got = tar_members(http(it["urls"][1], stream=True), set(tsv_map(tsv)))
            for _, b in got:
                audio.add(b)
            sel["members"] = [n for n, _ in got]
            dirty |= audio.finalize()
        names = sel.get("members") or []
        if len(names) != len(audio.files()):
            raise Fail(3, f"{iid}: select.members does not match raw audio parts")
        lines = [fleurs_line(tsv, [n[5:] for n in names])]
        join_wavs([conv(p, tmp) for p in audio.files()], out, SR)
    else:
        raise Fail(3, f"{iid}: unknown dataset")
    return out, lines, route, STATE["bytes"] > before, n_rec, chosen.entry["sha256"], dirty


# ---------------------------------------------------------------- golden dir

def write_lock(golden, texts):
    """D-08: compares the new reference texts ({relative path: text}) with refs.lock BEFORE writing any
    of them, so a converter change can never overwrite the frozen references (WR-10)."""
    data = {p: t.encode("utf-8") for p, t in texts.items()}
    text = "".join(f"{sha(data[p])}  {p}\n" for p in sorted(data))
    lock = golden / "refs.lock"
    if lock.exists() and lock.read_text(encoding="utf-8") != text:
        raise Fail(3, "refs.lock differs from the new references; references and lock left untouched")
    for p, b in data.items():
        (golden / p).write_bytes(b)
    if lock.exists():
        return "verified"
    lock.write_text(text, encoding="utf-8")
    return "written"


def dump(m):
    return json.dumps(m, indent=2, ensure_ascii=False) + "\n"


def where(it):
    s = it["select"]
    if it["dataset"] == AMI:
        return f"{s['meeting']} {s['start_s']}-{s['end_s']} s"
    if it["dataset"] == FLEURS:
        return f"{s['config']} test"
    if it["dataset"] == MUCS:
        return f"test offset {s['offset']}"
    return f"{s['config']} test rows {','.join(map(str, s['rows']))}" + (f" to {s['end_s']} s" if s.get("end_s") else "")


def run(golden, manifest):
    m = json.loads(manifest.read_text(encoding="utf-8"))
    golden.mkdir(parents=True, exist_ok=True)
    for d in ("audio", "refs", "coverage"):
        (golden / d).mkdir(exist_ok=True)
    raw = golden / "raw"
    raw.mkdir(mode=0o700, exist_ok=True)
    raw.chmod(0o700)
    STATE["bytes"] = 0
    clips, cov, refs, src_lines, long_, fallback = [], [], {}, [], None, 0
    multi = set(m["deepgram_languages"]["multi"])
    for it in m["items"]:
        with tempfile.TemporaryDirectory() as tmp:
            out, lines, route, fetched, n_rec, digest, dirty = process(it, golden, tmp)
        if dirty:
            manifest.write_text(dump(m), encoding="utf-8")
        iid, role = it["id"], it["role"]
        source = {"dataset": it["dataset"], "licence": it["licence"], "item": where(it)}
        rel = out.relative_to(golden).as_posix()
        if role != "long":
            ref = Path("coverage" if role == "coverage" else "refs", f"{iid}.txt").as_posix()
            refs[ref] = "".join(ln + "\n" for ln in lines)  # written by write_lock after the lock check
        if role == "clip":
            clips.append({"id": iid, "file": rel, "class": it["class"], "speakers": it["speakers"], "source": source})
        elif role == "long":
            long_ = {"id": iid, "file": rel, "source": source}
        else:
            cov.append({"id": iid, "lang": it["lang"], "file": rel, "multi": it["lang"] in multi,
                        "metric": metric(it["lang"]), "source": source})
        with wave.open(str(out), "rb") as w:
            secs = w.getnframes() / SR
        print(f"ITEM {iid} {it['dataset']} {it['licence']} audio_s={secs:.3f} sha256={digest} route={route} "
              f"fetch={'downloaded' if fetched else 'reused'}")
        if route == "reconstructed":
            fallback = 1
            print(f"AMI-FALLBACK {it['select']['meeting']}: reconstructed from {n_rec} utterances")
        src_lines.append(f"## {iid}\n\n- dataset: {it['dataset']}\n- licence: {it['licence']}\n"
                         f"- attribution: {it['attribution']}\n- urls: {' '.join(it['urls'])}\n"
                         f"- select: {where(it)}\n- audio sha256 ({route}): {digest}\n")
    lock_status = write_lock(golden, refs)
    unt = untested(m, [c["lang"] for c in cov])
    g = {"convention": "codemix-v1", "basis": "public-set", "clips": clips}
    if long_:
        g["long"] = long_
    if cov:
        g["coverage"] = {"languages_pinned_utc": m["deepgram_languages"]["pinned_utc"], "untested": unt, "items": cov}
    (golden / "golden.json").write_text(json.dumps(g, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"REFS-LOCK {lock_status} {len(refs)}")
    (golden / "SOURCES.md").write_text("# Sources\n\n" + "\n".join(src_lines), encoding="utf-8")
    print(f"FETCH-SUMMARY items={len(m['items'])} clips={len(clips)} coverage={len(cov)} untested={len(unt)} "
          f"downloaded_mb={math.ceil(STATE['bytes'] / 1e6)} ami_fallback={fallback}")


def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    ap.add_argument("--golden", required=True, type=Path)
    ap.add_argument("--manifest", type=Path, default=Path(__file__).resolve().parent / "public-manifest.json")
    a = ap.parse_args(argv)
    if CONVERT is _convert and not shutil.which("ffmpeg"):
        print("ERROR: ffmpeg not found", file=sys.stderr)
        return 2
    try:
        run(a.golden, a.manifest)
    except Fail as e:
        print(f"ERROR: {e}", file=sys.stderr)
        return e.code
    except subprocess.CalledProcessError:
        print("ERROR: ffmpeg could not convert a downloaded file", file=sys.stderr)
        return 3
    return 0


if __name__ == "__main__":
    sys.exit(main())
