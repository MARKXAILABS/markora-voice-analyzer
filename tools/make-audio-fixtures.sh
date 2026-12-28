#!/usr/bin/env bash
# C-15 / D-31: writes the synthetic audio fixtures under fixtures/audio/ once, then SHA256SUMS.
# Every file comes from a generated sweep tone (no real audio, ever). CI never regenerates: it runs
# `sha256sum -c SHA256SUMS`. Each file must stay <= 100 KB and the set <= 1 MB.
# Usage: tools/make-audio-fixtures.sh [--force]   (refuses to overwrite existing fixtures without --force)
# Uncompressed and lossless formats (WAV, ALAC, FLAC) are resampled to 8 kHz and cut to 2 s so they fit
# the 100 KB cap (a 5 s 48 kHz s16 WAV alone is 480 KB).
set -euo pipefail
cd "$(dirname "$0")/.."

force=0
if [ "${1:-}" = "--force" ]; then force=1; elif [ $# -gt 0 ]; then echo "usage: $0 [--force]" >&2; exit 2; fi
command -v ffmpeg >/dev/null 2>&1 || { echo "MISSING: ffmpeg" >&2; exit 2; }

out=fixtures/audio
mkdir -p "$out"
if [ "$force" -eq 0 ] && [ -n "$(ls -A "$out" 2>/dev/null)" ]; then
  echo "REFUSED: $out is not empty (pass --force to regenerate)" >&2
  exit 1
fi

src="aevalsrc='sin(2*PI*(200+200*t)*t)':s=48000:d=5"
bitexact="-map_metadata -1 -fflags +bitexact -flags:a +bitexact"

gen() { # gen <name> <ffmpeg output options...>
  name=$1; shift
  # shellcheck disable=SC2086
  ffmpeg -v error -y -f lavfi -i "$src" -ac 1 $bitexact "$@" "$out/$name"
}

small="-ar 8000 -t 2"

# Positives (9)
gen aac.m4a -c:a aac -b:a 48k
# shellcheck disable=SC2086
gen alac.m4a $small -c:a alac
gen cbr.mp3 -c:a libmp3lame -b:a 64k -id3v2_version 0 -write_id3v1 0
gen vbr-id3.mp3 -c:a libmp3lame -q:a 6 -id3v2_version 3 -metadata title=fixture
# shellcheck disable=SC2086
gen s16.wav $small -c:a pcm_s16le
# shellcheck disable=SC2086
gen f32.wav $small -c:a pcm_f32le
gen opus.ogg -c:a libopus -b:a 32k
gen opus.opus -c:a libopus -b:a 24k
gen vorbis.ogg -ac 2 -c:a vorbis -strict -2 # native encoder: stereo only, experimental (RESEARCH pitfall 9)

# Negatives (6): recognised-but-unstored formats, then non-audio
# shellcheck disable=SC2086
gen mp3-in.wav $small -c:a libmp3lame -b:a 32k -f wav # RIFF codec 0x55
gen adts.aac -c:a aac -b:a 48k -f adts
# shellcheck disable=SC2086
gen native.flac $small -c:a flac
size=$(wc -c < "$out/cbr.mp3" | tr -d ' ')
head -c $((size * 40 / 100)) "$out/cbr.mp3" > "$out/truncated.mp3"
printf 'This is a UTF-8 text file named like audio. It is not audio.\n' > "$out/text.mp3"
: > "$out/empty.mp3"

total=0
for f in "$out"/*; do
  case "$f" in */SHA256SUMS) continue ;; esac
  n=$(wc -c < "$f" | tr -d ' ')
  if [ "$n" -gt 102400 ]; then echo "FAIL: $f is $n bytes (> 100 KB)" >&2; exit 1; fi
  total=$((total + n))
done
if [ "$total" -gt 1048576 ]; then echo "FAIL: fixtures total $total bytes (> 1 MB)" >&2; exit 1; fi

sums=$(cd "$out" && for f in $(ls | LC_ALL=C sort); do
  case "$f" in SHA256SUMS*) ;; *) shasum -a 256 "$f" ;; esac
done)
printf '%s\n' "$sums" > "$out/SHA256SUMS"
echo "fixtures: $(awk 'END{print NR}' "$out/SHA256SUMS") files, $total bytes total"
