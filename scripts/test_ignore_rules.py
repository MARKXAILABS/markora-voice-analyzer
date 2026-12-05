#!/usr/bin/env python3
"""D-31 self-test (WR-09): .gitignore keeps secrets ignored under fixtures/, and the no-audio hook is
case-insensitive with the full extension list. Run from anywhere: python3 -I scripts/test_ignore_rules.py
"""
import os
import re
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SECRETS = ["release.keystore", "upload.jks", "x.key", "local.properties", ".env", ".env.local", "build/out.bin"]
AUDIO = ["opus", "ogg", "oga", "mp3", "m4a", "mp4", "wav", "flac", "aac", "aif", "aiff", "webm", "amr", "3gp", "caf", "wma"]


def ignored(path):
    p = subprocess.run(["git", "check-ignore", "--no-index", "-q", path], cwd=ROOT)
    assert p.returncode in (0, 1), f"git check-ignore failed for {path}"
    return p.returncode == 0


def secrets_stay_ignored_under_fixtures():
    for name in SECRETS:
        for path in (name, "fixtures/" + name, "fixtures/sub/" + name):
            assert ignored(path), f"{path} is not ignored"


def audio_ignored_except_fixtures():
    for ext in AUDIO:
        assert ignored(f"rec.{ext}") and ignored(f"a/b/rec.{ext}"), f"*.{ext} is not ignored"
        assert not ignored(f"fixtures/tone.{ext}"), f"fixtures/tone.{ext} must stay committable"


def no_audio_hook_regex():
    with open(os.path.join(ROOT, ".pre-commit-config.yaml")) as f:
        text = f.read()
    m = re.search(r"- id: no-audio\n(?:\s+\S.*\n)*?\s+files: (\S+)\n", text)
    assert m, "no-audio hook has no files: pattern"
    rx = re.compile(m.group(1))
    for ext in AUDIO:
        for name in (f"rec.{ext}", f"REC.{ext.upper()}", f"dir/Rec.{ext.capitalize()}"):
            assert rx.search(name), f"no-audio hook misses {name}"
    for name in ("notes.md", "opus.kt", "a.mp3.txt"):
        assert not rx.search(name), f"no-audio hook wrongly matches {name}"


def main():
    for t in (secrets_stay_ignored_under_fixtures, audio_ignored_except_fixtures, no_audio_hook_regex):
        try:
            t()
        except AssertionError as e:
            print(f"FAIL {t.__name__}: {e}")
            sys.exit(1)
        print(f"ok {t.__name__}")


if __name__ == "__main__":
    main()
