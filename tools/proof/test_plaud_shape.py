"""Self-check for plaud_shape.py: generated tones only. Needs ffmpeg. Prints `ok <name>` per case and ends non-zero at the
first failure."""
import importlib.util
import io
import struct
import subprocess
import sys
import tempfile
from pathlib import Path

sys.dont_write_bytecode = True
HERE = Path(__file__).resolve().parent
_spec = importlib.util.spec_from_file_location("plaud_shape", HERE / "plaud_shape.py")
plaud_shape = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(plaud_shape)

FIXTURE = HERE.parent.parent / "fixtures" / "audio" / "plaud-shape.ogg"
PACKET = 960  # one 20 ms packet at 48 kHz


def crc(b):
    """Its own CRC, bit by bit, so that a fault in the tool's table is seen."""
    c = 0
    for x in b:
        c ^= x << 24
        for _ in range(8):
            c = ((c << 1) ^ 0x04C11DB7) & 0xFFFFFFFF if c & 0x80000000 else c << 1
    return c


def pages(data):
    """(flags, granule, serial, sequence, lacing, body) of every page; the checksum of each is right."""
    out, pos = [], 0
    while pos < len(data):
        assert data[pos:pos + 5] == b"OggS\0", f"no page at {pos}"
        flags, granule, serial, seq, check, n = struct.unpack("<BqIIIB", data[pos + 5:pos + 27])
        lacing = data[pos + 27:pos + 27 + n]
        end = pos + 27 + n + sum(lacing)
        assert crc(data[pos:pos + 22] + bytes(4) + data[pos + 26:end]) == check, "checksum"
        out.append((flags, granule, serial, seq, lacing, data[pos + 27 + n:end]))
        pos = end
    return out


def same_layout_as_the_fixture(tmp):
    # The tone that tools/make-plaud-shape-fixture.sh writes the fixture from.
    tone = tmp / "tone.wav"
    subprocess.run(["ffmpeg", "-v", "error", "-f", "lavfi", "-i", "aevalsrc='sin(2*PI*(200+200*t)*t)':s=48000:d=2", "-ac", "1", str(tone)], check=True)
    out = tmp / "shape.ogg"
    r = subprocess.run([sys.executable, "-I", str(HERE / "plaud_shape.py"), str(tone), str(out)], capture_output=True, text=True)
    assert r.returncode == 0, r.stderr
    assert str(tmp) not in r.stdout + r.stderr, "a path is printed"

    made, want = pages(out.read_bytes()), pages(FIXTURE.read_bytes())
    assert len(made) == len(want)
    audio, data = made[0][2], made[1][2]
    assert audio != data
    for i, (m, w) in enumerate(zip(made, want)):
        assert (m[0], m[2] == audio, m[3]) == (w[0], w[2] == want[0][2], w[3]), f"page {i}: flags, stream, sequence"
        # Another ffmpeg may cut the end of the tone one packet earlier or later.
        assert m[1] == w[1] or (i >= len(want) - 2 and abs(m[1] - w[1]) <= PACKET), f"page {i}: granule {m[1]} {w[1]}"
        if m[2] == data:
            assert (m[4], m[5]) == (w[4], w[5]), f"page {i}: the data stream"
        elif i > 2:
            assert set(m[4]) == set(w[4]) == {80}, f"page {i}: 32 kbit/s in 20 ms packets"
            assert m[4] == w[4] or (i == len(want) - 2 and abs(len(m[4]) - len(w[4])) <= 1), f"page {i}: packets"
    assert made[0][5][8:19] == want[0][5][8:19] == bytes([1, 1, 0, 0]) + struct.pack("<I", 16000) + bytes(3), "OpusHead"
    assert f"PROOF shape_ms: {made[-1][1] // 48}" in r.stdout.splitlines()

    refused = subprocess.run([sys.executable, "-I", str(HERE / "plaud_shape.py"), str(tmp / "none.wav"), str(tmp / "none.ogg")], capture_output=True, text=True)
    assert refused.returncode != 0 and str(tmp) not in refused.stdout + refused.stderr
    assert not (tmp / "none.ogg").exists(), "half a file must not look like a whole one"
    before = out.read_bytes()
    assert subprocess.run([sys.executable, "-I", str(HERE / "plaud_shape.py"), str(tone), str(out)], capture_output=True).returncode != 0
    assert out.read_bytes() == before, "an existing file is never written over"


def source_page(flags, granule, seq, packets):
    lacing = b"".join(bytes([255] * (len(p) // 255) + [len(p) % 255]) for p in packets)
    page = b"OggS\0" + struct.pack("<BqIIIB", flags, granule, 7, seq, 0, len(lacing)) + lacing + b"".join(packets)
    return page[:22] + struct.pack("<I", crc(page)) + page[26:]


def written_page_by_page(_):
    """What the tool holds never grows with the recording, so 30 hours fit in memory."""
    count = 3_000

    class Source(io.RawIOBase):
        read_bytes = 0

        def __init__(self):
            head = b"OpusHead" + struct.pack("<BBHIhB", 1, 1, 312, 16000, 0, 0)
            self.pages = iter([source_page(2, 0, 0, [head]), source_page(0, 0, 1, [b"OpusTags" + bytes(8)])]
                              + [source_page(4 if i == count else 0, i * 18 * PACKET, i + 1, [bytes([i % 251]) * 80] * 18) for i in range(1, count + 1)])
            self.rest = b""

        def readable(self):
            return True

        def readinto(self, into):
            if not self.rest:
                self.rest = next(self.pages, b"")
            n = min(len(into), len(self.rest))
            into[:n], self.rest = self.rest[:n], self.rest[n:]
            Source.read_bytes += n
            return n

    class Out(io.BytesIO):
        most_held = 0

        def write(self, b):
            n = super().write(b)
            Out.most_held = max(Out.most_held, Source.read_bytes - self.tell())
            return n

    out = Out()
    samples = plaud_shape.rewrite(Source(), out)
    assert samples == count * 18 * PACKET
    assert Source.read_bytes > 4_000_000 and Out.most_held < 10_000, f"{Out.most_held} bytes were held back"
    made = pages(out.getvalue())
    assert len(made) == 3 + 2 * count
    assert [p[0] for p in made[-2:]] == [4, 4] and not any(p[0] for p in made[2:-2])

    # A source that stops in the middle of a page is an error, not a short recording.
    whole = source_page(2, 0, 0, [b"OpusHead" + bytes(11)]) + source_page(0, 0, 1, [b"OpusTags"]) + source_page(0, 960, 2, [bytes(80)])
    for cut in (whole[:-1], whole, b"", b"RIFF" + bytes(100)):
        try:
            plaud_shape.rewrite(io.BytesIO(cut), io.BytesIO())
        except ValueError:
            continue
        raise AssertionError("half a file was taken for a whole one")


if __name__ == "__main__":
    for case in (same_layout_as_the_fixture, written_page_by_page):
        with tempfile.TemporaryDirectory() as d:
            case(Path(d).resolve())
        print(f"ok {case.__name__}", flush=True)
