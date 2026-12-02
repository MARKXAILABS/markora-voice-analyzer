#!/usr/bin/env bash
# C-07 operator-input preflight: one READY/MISSING row per input; exit 0 only when all are READY.
# usage: scripts/operator-preflight.sh [--only deepgram-key,anthropic-key,golden,long,fold]
# Keys are checked for presence only: the Keychain value is never read or printed (D-31, C-08).
set -uo pipefail

ALL="deepgram-key,anthropic-key,golden,long,fold"
ADB=/opt/homebrew/share/android-commandlinetools/platform-tools/adb # C-04
GOLDEN_DIR=${MARKORA_GOLDEN_DIR:-$HOME/MarkoraGolden}
ACCOUNT=${USER:-$(id -un)}

usage() { echo "usage: scripts/operator-preflight.sh [--only $ALL]" >&2; exit 2; }

only=$ALL
while [ "$#" -gt 0 ]; do
  case $1 in
    --only) [ "$#" -ge 2 ] || usage; only=$2; shift 2 ;;
    -h|--help) usage ;;
    *) usage ;;
  esac
done

# Golden/long checks run in python: golden.json is parsed from a path argument (never shell-interpolated)
# and durations are compared exactly with Fraction, inclusive bounds (C-07).
read -r -d '' PY <<'EOF'
import json, os, subprocess, sys
from fractions import Fraction

mode, gdir = sys.argv[1], sys.argv[2]
fix = "run: python3 -I tools/stt-eval/fetch_public.py --golden %s (Claude runs it in 01-10)" % gdir

def out(ok, detail):
    print("%s %s %s" % ("READY" if ok else "MISSING", mode, detail))
    sys.exit(0 if ok else 1)

def duration(rel):
    root = os.path.realpath(gdir)
    path = os.path.realpath(os.path.join(root, rel)) if isinstance(rel, str) and rel else ""
    if not path.startswith(root + os.sep):
        return None, "file %r is not inside the golden dir" % (rel,)
    if not os.path.isfile(path):
        return None, "file %s absent" % rel
    try:
        r = subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration",
                            "-of", "csv=p=0", path], capture_output=True, text=True, timeout=60)
    except FileNotFoundError:
        return None, "ffprobe not found (brew install ffmpeg)"
    try:
        return Fraction(r.stdout.strip()), None
    except (ValueError, ZeroDivisionError):
        return None, "ffprobe could not read the duration of %s" % rel

try:
    with open(os.path.join(gdir, "golden.json"), encoding="utf-8") as f:
        g = json.load(f)
    if not isinstance(g, dict):
        raise ValueError("not an object")
except FileNotFoundError:
    out(False, "golden.json absent in %s; %s" % (gdir, fix))
except (ValueError, OSError) as e:
    out(False, "golden.json unreadable (%s); %s" % (type(e).__name__, fix))

if mode == "long":
    lng = g.get("long")
    if not isinstance(lng, dict):
        out(False, "golden.json has no long entry; %s" % fix)
    d, err = duration(lng.get("file"))
    if err:
        out(False, "%s: %s; %s" % (lng.get("id"), err, fix))
    if d < 3540:
        out(False, "%s: %s s is under 3540 s; %s" % (lng.get("id"), float(d), fix))
    out(True, "%s: %s s (>= 3540 s)" % (lng.get("id"), float(d)))

clips = g.get("clips")
if not isinstance(clips, list):
    clips = []
problems, en, hi = [], 0, 0
for c in clips:
    if not isinstance(c, dict):
        problems.append("a clips entry is not an object")
        continue
    cid, cls = c.get("id"), c.get("class")
    if cls == "en":
        en += 1
    elif cls in ("hi", "hinglish"):
        hi += 1
    else:
        problems.append("clip %s: class %r is not en|hi|hinglish" % (cid, cls))
    d, err = duration(c.get("file"))
    if err:
        problems.append("clip %s: %s" % (cid, err))
    elif not 240 <= d <= 360:
        problems.append("clip %s: %s s outside [240, 360] s" % (cid, float(d)))
if len(clips) < 3:
    problems.append("%d clips listed, need >= 3" % len(clips))
if en < 1:
    problems.append("no en clip")
if hi < 2:
    problems.append("%d hi|hinglish clips, need >= 2" % hi)
if problems:
    out(False, "; ".join(problems) + "; " + fix)
out(True, "%d clips (en %d, hi|hinglish %d), each 240-360 s; DECISION-STRENGTH %s"
    % (len(clips), en, hi, "FULL" if len(clips) >= 6 else "WEAKER"))
EOF

check_key() { # $1 input name, $2 Keychain service
  if security find-generic-password -s "$2" -a "$ACCOUNT" >/dev/null 2>&1; then
    echo "READY $1 Keychain item $2 present (value not read)"
  else
    echo "MISSING $1 run: security add-generic-password -s $2 -a \"\$USER\" -w   (type the key at its prompt)"
    return 1
  fi
}

check_fold() {
  if [ ! -x "$ADB" ]; then
    echo "MISSING fold adb not found at $ADB; run: scripts/bootstrap-macos.sh"
    return 1
  fi
  local n
  n=$("$ADB" devices 2>/dev/null | grep -c $'\tdevice$')
  if [ "$n" -ne 1 ]; then
    echo "MISSING fold $n authorised devices in adb devices (need exactly 1); connect the Fold8 by USB, turn on USB debugging and accept the RSA prompt"
    return 1
  fi
  echo "READY fold model=$("$ADB" shell getprop ro.product.model 2>/dev/null | tr -d '\r')"
}

rc=0
IFS=, read -r -a inputs <<< "$only"
[ "${#inputs[@]}" -gt 0 ] || usage
for input in "${inputs[@]}"; do
  case ",$ALL," in *",$input,"*) ;; *) echo "unknown input '$input' (known: $ALL)" >&2; exit 2 ;; esac
done
for input in "${inputs[@]}"; do
  case $input in
    deepgram-key) check_key "$input" markora-deepgram || rc=1 ;;
    anthropic-key) check_key "$input" markora-anthropic || rc=1 ;;
    golden|long) python3 -I -c "$PY" "$input" "$GOLDEN_DIR" || rc=1 ;;
    fold) check_fold || rc=1 ;;
  esac
done
exit "$rc"
