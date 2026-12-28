#!/usr/bin/env bash
# 02-12: writes fixtures/audio/plaud-shape.ogg, a synthetic file laid out like a Plaud recording
# (no Plaud bytes, no real audio): a generated sweep tone as Opus (16 kHz mono, CELT-only 20 ms
# frames, 32 kbps CBR, 18 packets per page, OpusHead pre-skip 0) grouped with a second, non-audio
# logical stream (RFC 3533 section 4): a 300-byte BOS packet starting "PLAUD.AI" (the rest zeros),
# then one 23-byte zero packet on a page after each Opus page. Android's Ogg readers ignore the
# serial number, so this is the shape that broke Plaud playback on the Fold.
# Then rewrites that file's line in SHA256SUMS. Usage: tools/make-plaud-shape-fixture.sh
set -euo pipefail
cd "$(dirname "$0")/.."
command -v ffmpeg >/dev/null 2>&1 || { echo "MISSING: ffmpeg" >&2; exit 2; }
out=fixtures/audio
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

ffmpeg -v error -y -f lavfi -i "aevalsrc='sin(2*PI*(200+200*t)*t)':s=48000:d=2" -ac 1 -ar 16000 \
  -map_metadata -1 -fflags +bitexact -flags:a +bitexact \
  -c:a libopus -b:a 32k -vbr off -application lowdelay -frame_duration 20 -page_duration 360000 "$tmp/base.ogg"

python3 -I - "$tmp/base.ogg" "$out/plaud-shape.ogg" <<'EOF'
import struct, sys
T = []
for i in range(256):
    r = i << 24
    for _ in range(8): r = ((r << 1) ^ 0x04C11DB7) & 0xFFFFFFFF if r & 0x80000000 else (r << 1) & 0xFFFFFFFF
    T.append(r)
def crc(b):
    c = 0
    for x in b: c = ((c << 8) & 0xFFFFFFFF) ^ T[((c >> 24) ^ x) & 0xFF]
    return c
def page(htype, gran, serial, seq, body, laces):
    h = b'OggS' + struct.pack('<BBqIIIB', 0, htype, gran, serial, seq, 0, len(laces)) + bytes(laces)
    p = bytearray(h + body); p[22:26] = struct.pack('<I', crc(p)); return bytes(p)
def lace(n): return [255] * (n // 255) + [n % 255]
src = open(sys.argv[1], 'rb').read(); pages = []; pos = 0
while pos < len(src):
    _, ht, gr, ser, seq, _, n = struct.unpack('<BBqIIIB', src[pos+4:pos+27])
    laces = list(src[pos+27:pos+27+n]); body = src[pos+27+n:pos+27+n+sum(laces)]
    pages.append([ht, gr, ser, seq, body, laces]); pos += 27 + n + sum(laces)
head = bytearray(pages[0][4]); assert head[:8] == b'OpusHead'
head[10:12] = struct.pack('<H', 0); head[12:16] = struct.pack('<I', 16000)  # Plaud: pre-skip 0, input 16 kHz
opus = 1001; data = 1002
o = [page(2, 0, opus, 0, bytes(head), pages[0][5])]
o.append(page(2, 0, data, 0, b'PLAUD.AI' + bytes(292), lace(300)))
dseq = 1
for i, (ht, gr, _, seq, body, laces) in enumerate(pages[1:], 1):
    last = i == len(pages) - 1
    o.append(page(ht, gr, opus, seq, body, laces))
    if i >= 2:  # Plaud: a data page after each audio page, the data stream's EOS after the audio's
        o.append(page(4 if last else 0, gr, data, dseq, bytes(23), [23])); dseq += 1
open(sys.argv[2], 'wb').write(b''.join(o))
EOF

n=$(wc -c < "$out/plaud-shape.ogg" | tr -d ' ')
if [ "$n" -gt 102400 ]; then echo "FAIL: plaud-shape.ogg is $n bytes (> 100 KB)" >&2; exit 1; fi
line=$(cd "$out" && shasum -a 256 plaud-shape.ogg)
{ grep -v '  plaud-shape.ogg$' "$out/SHA256SUMS"; echo "$line"; } | LC_ALL=C sort -k2 > "$tmp/sums"
cp "$tmp/sums" "$out/SHA256SUMS"
echo "plaud-shape.ogg: $n bytes"
