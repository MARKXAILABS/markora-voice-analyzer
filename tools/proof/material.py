"""Builds the long recordings of the proofs from public audio (03-CONTRACTS.md #c-13-runner, D-08, D-10):

    python3 -I tools/proof/material.py fetch <number or name of a file>... | all
    python3 -I tools/proof/material.py build3h
    python3 -I tools/proof/material.py build30h <conversation> <quiet line> (six of them)

`fetch` takes files of one archive.org item, a public domain book read by many voices, into a folder that holds nothing else. A
number counts the book's files from 1. `build3h` joins the first hour of what is there, the second, and the first again.
`build30h` is the whole book, its beginning again, the conversation near both ends, and six spoken lines in quiet room noise.

Both write a recording in Plaud's shape and, beside it, the table that they print, one row for each piece, in ms:

    LAYOUT <what> <start> <end> <where it starts in what it was cut from>

Two rows with one name are the same sound again. Nothing is printed about where a file lies. In the table of the 30 hours follow, not
printed, the stretches in which the book or the conversation is as loud as speech, in ms of the recording:

    SPEECH <start> <end>
"""
from __future__ import annotations

import array
import functools
import importlib.util
import json
import math
import os
import re
import subprocess
import sys
import tempfile
import urllib.request
import wave
from pathlib import Path
from urllib.parse import urlsplit

sys.dont_write_bytecode = True  # the neighbours are loaded by file, and compiled files would name this Mac's folders
HERE = Path(__file__).resolve().parent
ITEM = "crimeandpunishment_1911_librivox"
FORMAT = "64Kbps MP3"
NAME = re.compile(r"[A-Za-z0-9][A-Za-z0-9._-]*\.mp3")
MOST_BYTES = 100_000_000  # of one file; the item's have about 15 MB
RATE = 16_000
HOUR_MS, QUIET_MS, TOTAL_MS = 3_600_000, 600_000, 108_000_000
LINES = 6
# A second as loud as this counts as speech. In the book and the talk of 03-15 a second of speech has about -30 dB and a pause -60 or less.
# ponytail: loudness only, so music, laughter or applause count as speech too. A detector of voices would tell them apart.
SPEECH_DB = -45


class Refused(Exception):
    """Says why in words that hold no path."""


def tool(name: str):
    """A neighbour, loaded by its file: `python3 -I` leaves this folder off the path."""
    spec = importlib.util.spec_from_file_location(name, HERE / f"{name}.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def says_why(act):
    @functools.wraps(act)
    def run(*args, **kw) -> int:
        try:
            act(*args, **kw)
            return 0
        except Refused as e:
            print(f"FAIL: {e}", file=sys.stderr)
        except (OSError, ValueError, wave.Error) as e:  # their texts can hold a path
            print(f"FAIL: {type(e).__name__}", file=sys.stderr)
        return 1
    return run


# ---- The book

class HttpsAtTheArchive(urllib.request.HTTPRedirectHandler):
    """The archive sends every download on to one of its own machines. Nobody else may answer, and never in the open."""

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        to = urlsplit(newurl)
        if to.scheme != "https" or not f".{to.hostname}".endswith(".archive.org"):
            raise Refused("the archive sent the request elsewhere")
        return super().redirect_request(req, fp, code, msg, headers, newurl)


OPEN = urllib.request.build_opener(HttpsAtTheArchive()).open


def sizes() -> dict[str, int]:
    """The files that may be fetched, in the order of the book, with their sizes."""
    with OPEN(f"https://archive.org/metadata/{ITEM}", timeout=60) as r:
        listed = {f["name"]: int(f["size"]) for f in json.load(r)["files"] if f.get("format") == FORMAT}
    for name, size in listed.items():
        if not NAME.fullmatch(name) or not 0 < size <= MOST_BYTES:
            raise Refused("the item lists a file with an unexpected name or size")
    return dict(sorted(listed.items()))


@says_why
def fetch(wanted: list[str], folder: Path) -> None:
    listed = sizes()
    names = list(listed) if wanted == ["all"] else []
    for w in wanted if not names else []:
        name = list(listed)[int(w) - 1] if re.fullmatch(r"[1-9]\d{0,3}", w) and int(w) <= len(listed) else w
        if name not in listed:
            raise Refused(f"not one of the item's {len(listed)} files of the kind {FORMAT}")
        names.append(name)
    folder.mkdir(parents=True, exist_ok=True)
    if {p.name.removesuffix(".part") for p in folder.iterdir()} - set(listed):
        raise Refused("the folder of the item holds something else")
    fetched = 0
    for name in dict.fromkeys(names):
        file, size = folder / name, listed[name]
        if file.exists():
            if file.stat().st_size != size:
                raise Refused("a file that is there already has another size than the item says")
            continue
        part = folder / f"{name}.part"  # half a file never has the name of a whole one
        got = 0
        with OPEN(f"https://archive.org/download/{ITEM}/{name}", timeout=60) as r, open(part, "wb") as out:
            while got <= size and (more := r.read(min(1 << 20, size + 1 - got))):
                got += out.write(more)
        if got != size:
            part.unlink()
            raise Refused("a file has another size than the item says")
        part.rename(file)
        fetched += 1
    print(f"PROOF fetched: {fetched} of {len(set(names))} files, the others were there")
    print(f"PROOF fetched_bytes: {sum(listed[n] for n in set(names))}")


# ---- Pieces of sound, each a WAV file of 16 kHz mono

def ffmpeg(*args: str) -> None:
    if subprocess.run(["ffmpeg", "-nostdin", "-v", "quiet", *args]).returncode != 0:
        raise Refused("ffmpeg could not read or write the audio")


def cut(source: list[str], out: Path, start_ms: int = 0, end_ms: int | None = None) -> int:
    """Writes that stretch of [source], counted in samples, and gives its length in ms."""
    end = "" if end_ms is None else f":end_sample={end_ms * RATE // 1000}"
    ffmpeg(*source, "-map", "0:a:0", "-af", f"aresample={RATE},atrim=start_sample={start_ms * RATE // 1000}{end},asetpts=N/SR/TB",
           "-ac", "1", "-c:a", "pcm_s16le", str(out))
    with wave.open(str(out), "rb") as w:
        ms = w.getnframes() * 1000 // RATE
    if end_ms is not None and ms != end_ms - start_ms:
        raise Refused(f"the source ends after {start_ms + ms} ms, and {end_ms} are needed: fetch more of the book")
    return ms


def book(folder: Path, work: Path) -> list[str]:
    """The files of the book as one source. They come from outside, so they are MP3 and nothing else: ffmpeg would follow a play list."""
    files = sorted(folder.glob("*.mp3"))
    if not files or not all(NAME.fullmatch(f.name) for f in files):
        raise Refused("no book: fetch it first")
    quoted = [str(f.resolve()).replace("'", "'\\''") for f in files]  # ffmpeg reads a relative name from where the list is
    (work / "book.txt").write_text("".join(f"file '{f}'\n" for f in quoted))
    return ["-f", "concat", "-safe", "0", "-protocol_whitelist", "file", "-format_whitelist", "concat,mp3", "-i", str(work / "book.txt")]


def own(file: Path) -> list[str]:
    """A recording that is on this Mac already."""
    return ["-protocol_whitelist", "file", "-format_whitelist", "mp3,wav,ogg,flac,mov", "-i", f"file:{os.path.abspath(file)}"]


def loud_seconds(file: Path) -> list[tuple[int, int]]:
    """Where a piece reaches [SPEECH_DB], measured second by second; neighbours are one stretch."""
    floor, found, at = (32_768 * 10 ** (SPEECH_DB / 20)) ** 2, [], 0
    with wave.open(str(file), "rb") as w:
        while block := array.array("h", w.readframes(RATE)):
            end = at + len(block) * 1000 // RATE
            if math.sumprod(block, block) >= floor * len(block):
                found.append((found.pop()[0] if found and found[-1][1] == at else at, end))
            at = end
    return found


def join(pieces: list[tuple[str, Path, int, int]], out: Path, inside: dict[str, list[tuple[str, int, int]]] | None = None,
         spoken: tuple[str, ...] = ()) -> None:
    """Joins the pieces (what, file, start in its source, length) and encodes them once. [inside]: rows for what lies in a piece.
    [spoken]: the pieces that are listened to for speech."""
    joined = pieces[0][1].with_name("joined.ffconcat")
    joined.write_text("ffconcat version 1.0\n" + "".join(f"file {p[1].name}\n" for p in pieces))
    if tool("plaud_shape").main([str(joined), str(out)]) != 0:
        raise Refused("the recording was not written")
    rows, speech, at = [], [], 0
    heard = {file: loud_seconds(file) for what, file, _, _ in pieces if what in spoken}
    for what, file, start, ms in pieces:
        rows.append(f"LAYOUT {what} {at} {at + ms} {start}\n")
        rows += [f"LAYOUT {name} {at + a} {at + b} 0\n" for name, a, b in (inside or {}).get(what, [])]
        for a, b in heard.get(file, []):  # over the joint of two pieces it is one stretch as well
            speech.append((speech.pop()[0] if speech and speech[-1][1] == at + a else at + a, at + b))
        at += ms
    out.with_suffix(".layout").write_text("".join(rows) + "".join(f"SPEECH {a} {b}\n" for a, b in speech))
    print("".join(rows), end="")
    if spoken:
        print(f"PROOF speech_s: {sum(b - a for a, b in speech) // 1000} in {len(speech)} stretches")


def workshop(out: Path):
    """A folder for the pieces beside [out]; it goes when the recording is there."""
    if out.exists() or out.with_suffix(".layout").exists():
        raise Refused("the new file exists already")
    return tempfile.TemporaryDirectory(dir=out.parent)


@says_why
def build3h(folder: Path, out: Path, hour_ms: int = HOUR_MS) -> None:
    with workshop(out) as d:
        work = Path(d)
        source = book(folder, work)
        one, two = [(f"hour{i + 1}", work / f"hour{i + 1}.wav", 0, cut(source, work / f"hour{i + 1}.wav", i * hour_ms, (i + 1) * hour_ms)) for i in (0, 1)]
        join([one, two, one], out)


def room(lines: list[Path], work: Path, ms: int) -> list[tuple[str, int, int]]:
    """Writes `quiet.wav`: room noise with the [lines] in it, 30 dB lower than they are. Gives where they lie."""
    if len(lines) != LINES:
        raise Refused(f"{LINES} quiet lines are needed")
    inputs, mix, rows = [], "", []
    for i, line in enumerate(lines):
        length = cut(own(line), work / f"line{i}.wav")
        start = (2 * i + 1) * ms // (2 * LINES)
        if length >= ms // (2 * LINES):
            raise Refused("a quiet line is too long")
        inputs += ["-i", str(work / f"line{i}.wav")]
        mix += f"[{i + 1}:a]volume=-30dB,adelay={start}:all=1[l{i}];"
        rows.append(("quiet_line", start, start + length))
    names = "".join(f"[l{i}]" for i in range(LINES))
    ffmpeg("-f", "lavfi", "-i", f"anoisesrc=color=brown:amplitude=0.003:seed=1:sample_rate={RATE}:duration={ms / 1000}", *inputs,
           "-filter_complex", f"{mix}[0:a]{names}amix=inputs={LINES + 1}:normalize=0:duration=first", "-ac", "1", "-c:a", "pcm_s16le", str(work / "quiet.wav"))
    return rows


@says_why
def build30h(folder: Path, talk: Path, lines: list[Path], out: Path,
             total_ms: int = TOTAL_MS, hour_ms: int = HOUR_MS, quiet_ms: int = QUIET_MS) -> None:
    with workshop(out) as d:
        work = Path(d)
        source = book(folder, work)
        quiet = room(lines, work, quiet_ms)

        def piece(n: int, start_ms: int, end_ms: int | None = None) -> tuple[str, Path, int, int]:
            file = work / f"book{n}.wav"
            return "book", file, start_ms, cut(source, file, start_ms, end_ms)

        first, rest = piece(0, 0, hour_ms), piece(1, hour_ms)
        conversation = ("talk", work / "talk.wav", 0, cut(own(talk), work / "talk.wav"))
        again_ms = total_ms - hour_ms - rest[3] - 2 * conversation[3] - quiet_ms
        if not hour_ms < again_ms <= hour_ms + rest[3]:
            raise Refused("the pieces do not make up the length")
        turn = again_ms - hour_ms
        join([first, conversation, rest, piece(2, 0, turn), ("quiet", work / "quiet.wav", 0, quiet_ms), conversation, piece(3, turn, again_ms)],
             out, {"quiet": quiet}, ("book", "talk"))


def main(args: list[str]) -> int:
    folder = Path.home() / f"{tool('detach').app_name()}-private" / "phase3" / "material"
    match args:
        case ["fetch", _, *_]:
            return fetch(args[1:], folder / ITEM)
        case ["build3h"]:
            return build3h(folder / ITEM, folder / "s3-three-hours.ogg")
        case ["build30h", talk, *lines] if len(lines) == LINES:
            return build30h(folder / ITEM, Path(talk), [Path(line) for line in lines], folder / "thirty-hours.ogg")
    print("usage: material.py fetch <number or name>...|all, or build3h, or build30h <conversation> <six quiet lines>", file=sys.stderr)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
