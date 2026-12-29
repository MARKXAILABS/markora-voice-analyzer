"""Encodes a recording into the shape of a file from a Plaud Note Pro (03-CONTRACTS.md #c-13-runner):

    python3 -I tools/proof/plaud_shape.py <audio file> <new .ogg file>

ffmpeg makes Opus as the device does (16 kHz mono, 20 ms packets, 32 kbit/s constant, 18 packets per page); this groups it
with the second, silent `PLAUD.AI` stream. The layout is the one of tools/make-plaud-shape-fixture.sh. Pages are written as they
come, so the length of a recording does not matter. Prints counts only.
"""
from __future__ import annotations

import os
import struct
import subprocess
import sys
from typing import BinaryIO, Iterator, NamedTuple

AUDIO, DATA = 1001, 1002
END = 4  # the page flag that ends a stream


class Page(NamedTuple):
    flags: int
    granule: int
    lacing: bytes
    body: bytes


def _table() -> list[int]:
    out = []
    for i in range(256):
        r = i << 24
        for _ in range(8):
            r = ((r << 1) ^ 0x04C11DB7) & 0xFFFFFFFF if r & 0x80000000 else (r << 1) & 0xFFFFFFFF
        out.append(r)
    return out


TABLE = _table()


def page(flags: int, granule: int, serial: int, seq: int, lacing: bytes, body: bytes) -> bytes:
    data = bytearray(b"OggS" + struct.pack("<BBqIIIB", 0, flags, granule, serial, seq, 0, len(lacing)) + lacing + body)
    c = 0
    for x in data:
        c = ((c << 8) & 0xFFFFFFFF) ^ TABLE[(c >> 24) ^ x]
    data[22:26] = struct.pack("<I", c)
    return bytes(data)


def _exactly(src: BinaryIO, n: int) -> bytes:
    out = b""
    while len(out) < n:
        more = src.read(n - len(out))
        if not more:
            raise ValueError("the Ogg stream is cut")
        out += more
    return out


def read_pages(src: BinaryIO) -> Iterator[Page]:
    """The pages of a file with one stream. It has to reach the page that ends the stream."""
    while True:
        head = _exactly(src, 27)
        if head[:5] != b"OggS\0":
            raise ValueError("not an Ogg page")
        flags, granule = struct.unpack("<Bq", head[5:14])
        lacing = _exactly(src, head[26])
        yield Page(flags, granule, lacing, _exactly(src, sum(lacing)))
        if flags & END:
            return


def rewrite(src: BinaryIO, out: BinaryIO) -> int:
    """Writes the Opus file [src] to [out] in Plaud's shape and gives its length in samples of 48 kHz."""
    pages = read_pages(src)
    first = next(pages)
    head = bytearray(first.body)
    if head[:8] != b"OpusHead" or len(head) != 19:
        raise ValueError("not Opus")
    head[10:16] = struct.pack("<HI", 0, 16000)  # Plaud: no pre-skip, input rate 16 kHz
    out.write(page(first.flags, 0, AUDIO, 0, first.lacing, bytes(head)))
    out.write(page(2, 0, DATA, 0, bytes([255, 45]), b"PLAUD.AI" + bytes(292)))
    tags = next(pages)
    out.write(page(tags.flags, tags.granule, AUDIO, 1, tags.lacing, tags.body))
    samples = 0
    for i, p in enumerate(pages, 1):
        out.write(page(p.flags, p.granule, AUDIO, i + 1, p.lacing, p.body))
        out.write(page(p.flags & END, p.granule, DATA, i, bytes([23]), bytes(23)))
        samples = p.granule
    return samples


def main(args: list[str]) -> int:
    if len(args) != 2:
        print("usage: plaud_shape.py <audio file> <new .ogg file>", file=sys.stderr)
        return 2
    source, target = args
    if os.path.exists(target):
        print("FAIL: the new file exists already", file=sys.stderr)
        return 1
    # `file:` and the absolute path: a name is never taken for an option, a protocol or a device.
    ffmpeg = subprocess.Popen(
        ["ffmpeg", "-nostdin", "-v", "quiet", "-i", "file:" + os.path.abspath(source), "-map", "0:a:0", "-ac", "1", "-ar", "16000",
         "-map_metadata", "-1", "-fflags", "+bitexact", "-flags:a", "+bitexact",
         "-c:a", "libopus", "-b:a", "32k", "-vbr", "off", "-application", "lowdelay", "-frame_duration", "20", "-page_duration", "360000",
         "-f", "ogg", "pipe:1"],
        stdout=subprocess.PIPE)
    part = target + ".part"  # half a file never has the name of a whole one
    try:
        with open(part, "wb") as out:
            samples = rewrite(ffmpeg.stdout, out)
            out.flush()
            size = out.tell()
        failed = ffmpeg.wait() != 0
    except ValueError:
        ffmpeg.kill()
        failed = True
    if failed:
        os.unlink(part)
        print("FAIL: ffmpeg could not encode the file", file=sys.stderr)
        return 1
    os.rename(part, target)
    print(f"PROOF shape_ms: {samples // 48}")
    print(f"PROOF shape_bytes: {size}")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
