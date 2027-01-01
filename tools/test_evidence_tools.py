#!/usr/bin/env python3
"""Hermetic self-test of tools/evidence.sh, tools/evidence-block.sh and tools/secret-shape-count.sh (C-01, 02-20, T-03-05-3).

Run: python3 -I tools/test_evidence_tools.py   (the CI secrets job runs it)

Prints `ok <case>` per case and exits non-zero on the first failure. Every fixture lives in a temp dir; no real
secret is ever read or written: the secret-shaped strings are assembled from pieces at run time. On macOS every
shell case also runs under /bin/bash (bash 3.2), the shell the gates meet on a stock Mac.
"""
import atexit
import os
import shutil
import subprocess
import sys
import tempfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BLOCK = os.path.join(ROOT, "tools", "evidence-block.sh")
COUNT = os.path.join(ROOT, "tools", "secret-shape-count.sh")
EVIDENCE = os.path.join(ROOT, "tools", "evidence.sh")
TMP = os.path.realpath(tempfile.mkdtemp())
atexit.register(shutil.rmtree, TMP, ignore_errors=True)
SHELLS = ["bash"] + (["/bin/bash"] if sys.platform == "darwin" else [])

# A JWT-shaped string, built from pieces so this file never holds one.
JWT = "ey" + "J" + "hbGciOiJIUzI1" + "NiJ9" + "." + "e30" + "." + "sig"


def fail(case, msg):
    print(f"FAIL {case}: {msg}")
    sys.exit(1)


def run(shell, *argv, **env):
    return subprocess.run([shell, *argv], cwd=ROOT, env={**os.environ, **env}, capture_output=True, text=True)


def fresh(name):
    d = tempfile.mkdtemp(prefix=name + "-", dir=TMP)
    return d


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(data if isinstance(data, bytes) else data.encode())


def block(claim, lines, rc):
    """One block in tools/evidence.sh's exact shape."""
    body = "".join(line + "\n" for line in lines)
    return f"### {claim}\n- utc: 2026-12-05T00:00:00Z\n- git: abc1234\n\n$ cmd\n\n```text\n{body}```\nexit={rc}\n\n"


def case_block_last_wins(shell):
    d = fresh("last")
    f = os.path.join(d, "ev.md")
    # The second block's output holds a bare ``` line and a "### c" line: both stay output.
    write(f, block("c", ["old-1"], 1) + block("c", ["new-1", "```", "### c", "new-2"], 0))
    p = run(shell, BLOCK, f, "c")
    want = "new-1\n```\n### c\nnew-2\nEXIT=0\n"
    if p.returncode != 0 or p.stdout != want:
        fail("block_last_wins", f"rc={p.returncode} out={p.stdout!r}")


def case_block_absent(shell):
    d = fresh("absent")
    f = os.path.join(d, "ev.md")
    write(f, block("c", ["x"], 0) + "### c-incomplete\n\n```text\nno exit line\n")
    for claim in ("d", "c-incomplete", "C", "c "):
        p = run(shell, BLOCK, f, claim)
        if p.returncode != 1 or p.stdout:
            fail("block_absent", f"claim {claim!r}: rc={p.returncode} out={p.stdout!r}")
    p = run(shell, BLOCK, os.path.join(d, "missing.md"), "c")
    if p.returncode != 1 or p.stdout:
        fail("block_absent", f"missing file: rc={p.returncode}")


def case_block_cut_off_does_not_borrow(shell):
    d = fresh("cutoff")
    f = os.path.join(d, "ev.md")
    cut = "### a\n- utc: 2026-12-05T00:00:00Z\n- git: abc1234\n\n$ cmd\n\n```text\npartial\n"
    write(f, cut + block("b", ["b-1"], 0))
    p = run(shell, BLOCK, f, "a")
    if p.returncode != 1 or p.stdout:
        fail("block_cut_off", f"claim a: rc={p.returncode} out={p.stdout!r}")
    p = run(shell, BLOCK, f, "b")
    if p.returncode != 0 or p.stdout != "b-1\nEXIT=0\n":
        fail("block_cut_off", f"claim b: rc={p.returncode} out={p.stdout!r}")


def case_block_claims_not_mixed(shell):
    d = fresh("mixed")
    f = os.path.join(d, "ev.md")
    claim = "SC5 secrets \\d+ [mac]"  # backslash and brackets: literal, never a regex
    write(f, block(claim, ["mine-1"], 0) + block("other", ["theirs-1"], 3) + block("SC5 secrets 12 m", ["regex-hit"], 0))
    p = run(shell, BLOCK, f, claim)
    if p.returncode != 0 or p.stdout != "mine-1\nEXIT=0\n":
        fail("block_claims_not_mixed", f"rc={p.returncode} out={p.stdout!r}")
    p = run(shell, BLOCK, f, "other")
    if p.returncode != 0 or p.stdout != "theirs-1\nEXIT=3\n":
        fail("block_claims_not_mixed", f"other: rc={p.returncode} out={p.stdout!r}")


def case_count_clean(shell):
    d = fresh("clean")
    write(os.path.join(d, "t", "a.txt"), "nothing here\n")
    write(os.path.join(d, "t", "sub", "b.json"), '{"title": "x"}\n')
    p = run(shell, COUNT, "x=" + os.path.join(d, "t"))
    if p.returncode != 0 or p.stdout != "SECRETS x files=2 hits=0\n":
        fail("count_clean", f"rc={p.returncode} out={p.stdout!r}")


def case_count_hit(shell):
    d = fresh("hit")
    write(os.path.join(d, "t", "clean.txt"), "fine\n")
    write(os.path.join(d, "t", "leak-name.log"), f"auth {JWT} end\n")
    p = run(shell, COUNT, "x=" + os.path.join(d, "t"))
    if p.returncode != 1 or p.stdout != "SECRETS x files=2 hits=1\n":
        fail("count_hit", f"rc={p.returncode} out={p.stdout!r}")
    if JWT in p.stdout + p.stderr or "leak-name" in p.stdout + p.stderr:
        fail("count_hit", "printed a matched line or a file name")


def case_count_skips_vault_audio(shell):
    d = fresh("vault")
    write(os.path.join(d, "data", "prefs.properties"), "speed=1.0\n")
    write(os.path.join(d, "data", "vault", "audio", "hidden-name.ogg"), f"OggS {JWT}")
    p = run(shell, COUNT, "x=" + os.path.join(d, "data"))
    if p.returncode != 0 or p.stdout != "SECRETS x files=1 hits=0\n":
        fail("count_skips_vault_audio", f"rc={p.returncode} out={p.stdout!r}")
    if "hidden-name" in p.stdout + p.stderr:
        fail("count_skips_vault_audio", "listed a vault audio file")


def case_count_binary(shell):
    d = fresh("binary")
    write(os.path.join(d, "t", "vault.db"), b"\x00\x01SQLite\x00" + JWT.encode() + b"\x00\xff")
    p = run(shell, COUNT, "x=" + os.path.join(d, "t", "vault.db"))
    if p.returncode != 1 or p.stdout != "SECRETS x files=1 hits=1\n":
        fail("count_binary", f"rc={p.returncode} out={p.stdout!r}")


def case_count_empty(shell):
    d = fresh("empty")
    os.makedirs(os.path.join(d, "t"))
    p = run(shell, COUNT, "x=" + os.path.join(d, "t"))
    if p.returncode != 2 or p.stdout != "SECRETS x EMPTY\n":
        fail("count_empty", f"rc={p.returncode} out={p.stdout!r}")


def case_count_symlink(shell):
    d = fresh("symlink")
    write(os.path.join(d, "real", "a.log"), f"auth {JWT} end\n")
    os.symlink(os.path.join(d, "real"), os.path.join(d, "link"))
    p = run(shell, COUNT, "x=" + os.path.join(d, "link"))
    if p.returncode != 1 or p.stdout != "SECRETS x files=1 hits=1\n":
        fail("count_symlink", f"rc={p.returncode} out={p.stdout!r}")


def case_count_shapes(shell):
    # Each shape is assembled from pieces so this file never holds one.
    shapes = {
        "google-access": "ya" + "29." + "a0Abc",
        "google-refresh": "1/" + "/" + "0" + "g" * 24,
        "google-client": "GOC" + "SPX-" + "abc",
        "access-field": '"access' + '_token": "x"',
        "lower-bearer": "authorization: bea" + "rer abc",
        "hex40": "key=" + "0a1b2c3d4e" * 4 + ";",  # pragma: allowlist secret
    }
    for name, text in shapes.items():
        d = fresh("shape-" + name)
        write(os.path.join(d, "t", "a.log"), text + "\n")
        p = run(shell, COUNT, "x=" + os.path.join(d, "t"))
        if p.returncode != 1 or p.stdout != "SECRETS x files=1 hits=1\n":
            fail("count_shapes", f"{name}: rc={p.returncode} out={p.stdout!r}")
    d = fresh("shape-hash64")
    write(os.path.join(d, "t", "a.log"), "sha256=" + "0a1b2c3d" * 8 + "\n")  # pragma: allowlist secret
    p = run(shell, COUNT, "x=" + os.path.join(d, "t"))
    if p.returncode != 0 or p.stdout != "SECRETS x files=1 hits=0\n":
        fail("count_shapes", f"hash64: rc={p.returncode} out={p.stdout!r}")


def case_count_missing(shell):
    d = fresh("missing")
    write(os.path.join(d, "t", "a.txt"), "fine\n")
    p = run(shell, COUNT, "x=" + os.path.join(d, "nope"), "y=" + os.path.join(d, "t"))
    if p.returncode != 2 or p.stdout != "SECRETS x MISSING\nSECRETS y files=1 hits=0\n":
        fail("count_missing", f"rc={p.returncode} out={p.stdout!r}")


def case_count_unreadable(shell):
    d = fresh("unreadable")
    write(os.path.join(d, "t", "a.txt"), "fine\n")
    locked = os.path.join(d, "t", "locked-name.txt")
    write(locked, "x\n")
    os.chmod(locked, 0)
    try:
        p = run(shell, COUNT, "x=" + os.path.join(d, "t"))
    finally:
        os.chmod(locked, 0o600)
    if p.returncode != 2 or p.stdout != "SECRETS x UNREADABLE files=2 unreadable=1\n":
        fail("count_unreadable", f"rc={p.returncode} out={p.stdout!r}")
    if "locked-name" in p.stdout + p.stderr:
        fail("count_unreadable", "printed a file name")


def case_evidence_roundtrip(shell):
    d = fresh("roundtrip")
    write(os.path.join(d, "t", "a.txt"), "fine\n")
    f = os.path.join(d, "ev.md")
    p = run(shell, EVIDENCE, f, "c", "--", shell, COUNT, "a=" + os.path.join(d, "t"))
    if p.returncode != 0:
        fail("evidence_roundtrip", f"evidence.sh rc={p.returncode} err={p.stderr!r}")
    p = run(shell, BLOCK, f, "c")
    if p.returncode != 0 or p.stdout != "SECRETS a files=1 hits=0\nEXIT=0\n":
        fail("evidence_roundtrip", f"rc={p.returncode} out={p.stdout!r}")


def case_evidence_refuses(shell):
    # One made-up value for each pattern of evidence.sh, assembled from pieces so this file never holds one.
    shapes = {
        "bearer": "Bea" + "rer abc",
        "jwt": JWT,
        "aws-query": "X-A" + "mz-Date=1",
        "signature": "Signa" + "ture=abc",
        "anthropic": "sk-" + "ant-abc",
        "token": "Tok" + "en " + "a1" * 10,
        "hex40": "0a1b2c3d4e" * 4,  # pragma: allowlist secret
    }
    d = fresh("refuses")
    f = os.path.join(d, "ev.md")
    for name, value in shapes.items():
        said = os.path.join(d, name)
        write(said, f"it says {value}; and more\n")
        places = {"output": ("c", "cat", said), "claim": (f"c {value}", "true"), "arguments": ("c", "true", value)}
        for place, (claim, *argv) in places.items():
            for before in (None, b"as before\n"):
                if before is not None:
                    write(f, before)
                elif os.path.exists(f):
                    os.remove(f)
                p = run(shell, EVIDENCE, f, claim, "--", *argv)
                after = open(f, "rb").read() if os.path.exists(f) else None
                if p.returncode != 3 or after != before or value in p.stdout + p.stderr:
                    fail("evidence_refuses", f"{name} in the {place}: rc={p.returncode} file={'as before' if after == before else 'changed'}")
    # What is as long as a hash or as a short commit is no key.
    for n in (12, 39, 41, 64):
        p = run(shell, EVIDENCE, f, "c", "--", "echo", ("0a1b2c3d4e" * 7)[:n])  # pragma: allowlist secret
        if p.returncode != 0:
            fail("evidence_refuses", f"{n} hex characters were refused: rc={p.returncode}")


def case_odd_bytes_hide_nothing(shell):
    # Half a letter of another script before the secret, as a cut line leaves it. Apple's grep gives up on such a line in a UTF-8 locale.
    d = fresh("bytes")
    said, f = os.path.join(d, "t", "a.log"), os.path.join(d, "ev.md")
    write(said, b"x\xe0\xa4 " + JWT.encode() + b"\n")
    p = run(shell, EVIDENCE, f, "c", "--", "cat", said, LC_ALL="en_US.UTF-8")
    if p.returncode != 3 or os.path.exists(f):
        fail("odd_bytes_hide_nothing", f"evidence.sh rc={p.returncode} file={'written' if os.path.exists(f) else 'not written'}")
    p = run(shell, COUNT, "x=" + os.path.join(d, "t"), LC_ALL="en_US.UTF-8")
    if p.returncode != 1 or p.stdout != "SECRETS x files=1 hits=1\n":
        fail("odd_bytes_hide_nothing", f"secret-shape-count.sh rc={p.returncode} out={p.stdout!r}")


CASES = [
    ("block_last_wins", case_block_last_wins),
    ("block_absent", case_block_absent),
    ("block_cut_off_does_not_borrow", case_block_cut_off_does_not_borrow),
    ("block_claims_not_mixed", case_block_claims_not_mixed),
    ("count_clean", case_count_clean),
    ("count_hit", case_count_hit),
    ("count_skips_vault_audio", case_count_skips_vault_audio),
    ("count_binary", case_count_binary),
    ("count_empty", case_count_empty),
    ("count_symlink", case_count_symlink),
    ("count_shapes", case_count_shapes),
    ("count_missing", case_count_missing),
    ("evidence_roundtrip", case_evidence_roundtrip),
    ("evidence_refuses", case_evidence_refuses),
    ("odd_bytes_hide_nothing", case_odd_bytes_hide_nothing),
]

if __name__ == "__main__":
    for path in (BLOCK, COUNT):
        if not os.access(path, os.X_OK):
            fail("setup", f"{os.path.relpath(path, ROOT)} is not executable")
    for name, fn in CASES:
        for shell in SHELLS:
            fn(shell)
        print(f"ok {name}")
    if os.geteuid() == 0:
        print("skip count_unreadable: root reads a mode-000 file")
    else:
        for shell in SHELLS:
            case_count_unreadable(shell)
        print("ok count_unreadable")
