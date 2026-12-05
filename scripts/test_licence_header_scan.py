#!/usr/bin/env python3
"""Red/green self-test of scripts/licence-header-scan.sh (D-30, WR-08). Run: python3 -I scripts/test_licence_header_scan.py

Planted licence strings are assembled at run time, so this file never matches the scan itself.
"""
import atexit
import os
import shutil
import subprocess
import sys
import tempfile

SCAN = os.path.join(os.path.dirname(os.path.abspath(__file__)), "licence-header-scan.sh")
TMP = os.path.realpath(tempfile.mkdtemp())
atexit.register(shutil.rmtree, TMP, ignore_errors=True)
ENV = dict(os.environ, GIT_CONFIG_NOSYSTEM="1", GIT_CONFIG_GLOBAL=os.devnull, GIT_CEILING_DIRECTORIES=TMP)
G = "G" + "PL"

HITS = {
    "a.kt": "// Licensed under " + G + "v3\n",
    "b.py": "# License: " + G + " v2 or later\n",
    "c.java": "/* distributed under the terms of the " + G + " */\n",
    "d.xml": "<!-- L" + G + "v2.1 -->\n",
    "e.c": "/* SPDX-License-Identifier: " + G + "-2.0-only */\n",
    "COPYING": "GNU GENERAL " + "PUBLIC LICENSE\nVersion 3\n",
    "f.gradle": "// A" + G + "-3.0\n",
}
CLEAN = {
    "ok.kt": "// SPDX-License-Identifier: MIT\nval gplot = 1 // not a licence\n",
    "NOTES.md": "We never ship " + G + "v3 code.\n",  # Markdown policy docs are excluded
}


def scan(files):
    d = tempfile.mkdtemp(dir=TMP)
    os.makedirs(os.path.join(d, "scripts"))
    shutil.copy(SCAN, os.path.join(d, "scripts", "licence-header-scan.sh"))
    for name, text in files.items():
        with open(os.path.join(d, name), "w") as f:
            f.write(text)
    subprocess.run(["git", "init", "-q"], cwd=d, env=ENV, check=True)
    subprocess.run(["git", "add", "-A"], cwd=d, env=ENV, check=True)
    p = subprocess.run(["bash", os.path.join(d, "scripts", "licence-header-scan.sh")], cwd=d, env=ENV,
                       capture_output=True, text=True)
    return p.returncode, p.stdout + p.stderr


def each_spelling_and_licence_file_fails():
    for name, text in HITS.items():
        rc, out = scan({name: text, **CLEAN})
        assert rc == 1 and out.startswith(name + ":1:"), f"{name}: exit {rc}\n{out}"


def clean_twin_passes():
    rc, out = scan(CLEAN)
    assert rc == 0 and "LICENCE-HEADER-SCAN: clean" in out, f"exit {rc}\n{out}"


def main():
    for t in (each_spelling_and_licence_file_fails, clean_twin_passes):
        try:
            t()
        except AssertionError as e:
            print(f"FAIL {t.__name__}: {e}")
            sys.exit(1)
        print(f"ok {t.__name__}")


if __name__ == "__main__":
    main()
