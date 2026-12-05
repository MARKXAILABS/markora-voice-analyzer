#!/usr/bin/env python3
"""Red/green self-test of scripts/privacy-scan.sh on throwaway repos (D-22). Run: python3 -I scripts/test_privacy_scan.py

Every planted value is assembled at run time from pieces, so this file never matches the scan itself.
"""
import atexit
import hashlib
import os
import shutil
import subprocess
import sys
import tempfile

SCAN = os.path.join(os.path.dirname(os.path.abspath(__file__)), "privacy-scan.sh")
TMP = os.path.realpath(tempfile.mkdtemp())
atexit.register(shutil.rmtree, TMP, ignore_errors=True)
ENV = dict(os.environ, GIT_CONFIG_NOSYSTEM="1", GIT_CONFIG_GLOBAL=os.devnull, GIT_CEILING_DIRECTORIES=TMP)

OK_ID = "t" + "@" + "example.com"
NAME = "zq" + "operator"
HOME_PATH = "/Users/" + NAME
EMAIL = "zq.person" + "@" + "corpmail" + ".io"
PHONE_IN = "+91 " + "98765" + " 43210"
PHONE_BARE = "98765" + "43210"
PHONE_INTL = "+44 " + "20" + "7946" + "0958"
TOKEN = "sk-" + "ant-" + "Ab1_" * 6
PHONE_TRUNK0 = "0" + PHONE_BARE
PHONE_91 = "91" + PHONE_BARE
PHONE_334 = "987 " + "654 " + "3210"
PHONE_US = "(415) " + "555-" + "0123"
HOME_LOWER = "/users/" + NAME
HOME_WIN = "C:\\Users\\" + NAME
PLANTED = [NAME, HOME_PATH, EMAIL, PHONE_IN, PHONE_BARE, PHONE_INTL.replace(" ", ""), "7946" + "0958", TOKEN,
           PHONE_334, "555-" + "0123"]


def git(d, *args, email=OK_ID):
    subprocess.run(["git", "-c", "user.name=t", "-c", "user.email=" + email, "-c", "commit.gpgsign=false", *args],
                   cwd=d, env=ENV, check=True, capture_output=True)


def repo():
    d = tempfile.mkdtemp(dir=TMP)
    git(d, "init", "-q")
    return d


def commit(d, files, msg="c", email=OK_ID, delete=()):
    for name, text in files.items():
        with open(os.path.join(d, name), "w") as f:
            f.write(text)
    for name in delete:
        os.remove(os.path.join(d, name))
    git(d, "add", "-A")
    git(d, "commit", "-q", "--allow-empty", "-m", msg, email=email)
    return subprocess.run(["git", "rev-parse", "HEAD"], cwd=d, env=ENV, check=True,
                          capture_output=True, text=True).stdout.strip()


def scan(d):
    p = subprocess.run([SCAN], cwd=d, env=ENV, capture_output=True, text=True)
    out = p.stdout + p.stderr
    leaked = [v for v in PLANTED if v in out]
    assert not leaked, "planted value in scan output"
    return p.returncode, out


def expect(d, rc, *lines):
    got, out = scan(d)
    assert got == rc, f"exit {got}, want {rc}:\n{out}"
    for line in lines:
        assert line in out.splitlines(), f"missing {line!r}:\n{out}"
    return out


def clean_repo_passes():
    d = repo()
    commit(d, {"README.md": "hello\nshared: /Users/Shared\n"}, msg="init\n\nCo-Authored-By: C <noreply@anthropic.com>")
    expect(d, 0, "PRIVACY-SCAN hits=0 revs=1")


def home_in_past_commit_fails():
    d = repo()
    r1 = commit(d, {"notes.txt": "first\npath " + HOME_PATH + "/x\n"})
    commit(d, {"keep.txt": "ok\n"}, delete=["notes.txt"])
    out = expect(d, 1, f"HIT home {r1[:12]}:notes.txt:2", "PRIVACY-SCAN hits=1 revs=2")
    assert "worktree" not in out, out
    twin = repo()  # clean twin: same shape, allowed form only
    commit(twin, {"notes.txt": "first\npath /Users/<name>/x\n"})
    commit(twin, {"keep.txt": "ok\n"}, delete=["notes.txt"])
    expect(twin, 0, "PRIVACY-SCAN hits=0 revs=2")


def home_in_message_fails():
    d = repo()
    r = commit(d, {"a.txt": "a\n"}, msg="subject\n\nsee " + HOME_PATH + "/proj")
    expect(d, 1, f"HIT home {r[:12]}:message:3", "PRIVACY-SCAN hits=1 revs=1")


def email_rules():
    d = repo()
    r = commit(d, {"f.txt": "mail " + EMAIL + "\n"})
    expect(d, 1, f"HIT email {r[:12]}:f.txt:1", "HIT email worktree:f.txt:1")
    d = repo()
    r = commit(d, {"a.txt": "a\n"}, email=EMAIL)
    expect(d, 1, f"HIT email {r[:12]}:identity:1", f"HIT email {r[:12]}:identity:2")
    d = repo()
    allowed = ["123+t@users.noreply.github.com", "noreply@github.com", "noreply@anthropic.com",
               "a@example.com", "b@example.org", "c@example.net"]
    commit(d, {"f.txt": "\n".join(allowed) + "\n"}, email="9+t@users.noreply.github.com")
    expect(d, 0, "PRIVACY-SCAN hits=0 revs=1")


def phone_rules():
    for value, cls in [(PHONE_IN, "phone-in"), ("call " + PHONE_BARE + " now", "phone-in"), (PHONE_INTL, "phone-intl"),
                       ("call " + PHONE_TRUNK0, "phone-in"), (PHONE_91, "phone-in"), ("tel " + PHONE_334, "phone-in"),
                       (PHONE_US + " office", "phone-intl"), ("cd " + HOME_LOWER + "/x", "home"),
                       ("dir " + HOME_WIN + "\\Desktop", "home")]:
        d = repo()
        r = commit(d, {"p.txt": "x\n" + value + "\n"})
        expect(d, 1, f"HIT {cls} {r[:12]}:p.txt:2")
    d = repo()
    digest = hashlib.sha256(b"fixture").hexdigest()
    commit(d, {"p.txt": f"https://example.com/articles/{PHONE_BARE}-slug\n{digest}  a.tar.gz\n"})
    expect(d, 0, "PRIVACY-SCAN hits=0 revs=1")


def token_value_shapes():
    d = repo()
    r = commit(d, {"t.txt": "key " + TOKEN + "\n"})
    expect(d, 1, f"HIT token {r[:12]}:t.txt:1")
    d = repo()
    names = ("Bearer , eyJ[A-Za-z0-9_-]{8,}\\., X-Amz-, Signature=, sk-ant-, Token [A-Za-z0-9]{20,}\n"
             "grep -qE 'Bearer |eyJ[A-Za-z0-9_-]{8,}\\.|X-Amz-|Signature=|sk-ant-|Token [A-Za-z0-9]{20,}'\n")
    commit(d, {"c01.md": names})
    expect(d, 0, "PRIVACY-SCAN hits=0 revs=1")


def binary_blob_scanned():
    d = repo()
    with open(os.path.join(d, "shot.png"), "wb") as f:
        f.write(b"\x89PNG\x00\x01 exif " + HOME_PATH.encode() + b" \x00 " + EMAIL.encode() + b"\n")
    r = commit(d, {})
    out = expect(d, 1, "PRIVACY-SCAN hits=4 revs=1")
    for cls in ("home", "email"):
        assert f"HIT {cls} {r[:12]}:shot.png:1" in out and f"HIT {cls} worktree:shot.png:1" in out, (cls, out)
    twin = repo()  # clean binary: still scanned, nothing planted
    with open(os.path.join(twin, "shot.png"), "wb") as f:
        f.write(b"\x89PNG\x00\x01 exif /Users/Shared \x00\n")
    commit(twin, {})
    expect(twin, 0, "PRIVACY-SCAN hits=0 revs=1")


def annotated_tag_scanned():
    d = repo()
    commit(d, {"a.txt": "a\n"})
    git(d, "tag", "-a", "v1", "-m", "release\n\nsee " + HOME_PATH + "/proj")
    tag = subprocess.run(["git", "rev-parse", "v1"], cwd=d, env=ENV, check=True,
                         capture_output=True, text=True).stdout.strip()
    expect(d, 1, f"HIT home {tag[:12]}:tag:8", "PRIVACY-SCAN hits=1 revs=1")
    d = repo()
    commit(d, {"a.txt": "a\n"})
    git(d, "tag", "-a", "v1", "-m", "release")
    git(d, "tag", "-a", "v2", "-m", "release", email=EMAIL)  # tagger identity is part of the tag object
    tag = subprocess.run(["git", "rev-parse", "v2"], cwd=d, env=ENV, check=True,
                         capture_output=True, text=True).stdout.strip()
    expect(d, 1, f"HIT email {tag[:12]}:tag:4", "PRIVACY-SCAN hits=1 revs=1")


def allowed_forms_pass():
    d = repo()
    commit(d, {"a.md": "/Users/<name>/x\n/Users/Shared/y\n~/Markora-private/phase1/\n"},
           msg="docs: /Users/<name> and ~/Markora-private/")
    expect(d, 0, "PRIVACY-SCAN hits=0 revs=1")


def no_match_text_in_output():
    d = repo()
    body = "\n".join([HOME_PATH, EMAIL, PHONE_IN, PHONE_BARE, PHONE_INTL, TOKEN]) + "\n"
    commit(d, {"all.txt": body}, msg="leak " + HOME_PATH + " " + EMAIL, email=EMAIL)
    rc, out = scan(d)  # scan() asserts no planted value is in stdout or stderr
    assert rc == 1, out
    assert all(ln.startswith(("HIT ", "PRIVACY-SCAN ")) for ln in out.splitlines()), out
    for cls in ("home", "email", "phone-in", "phone-intl", "token"):
        assert f"HIT {cls} worktree:all.txt:" in out, (cls, out)


def usage_exit_2():
    d = tempfile.mkdtemp(dir=TMP)
    rc, out = scan(d)
    assert rc == 2, (rc, out)
    d = repo()
    p = subprocess.run([SCAN, "extra"], cwd=d, env=ENV, capture_output=True, text=True)
    assert p.returncode == 2, p


def main():
    for t in (clean_repo_passes, home_in_past_commit_fails, home_in_message_fails, email_rules, phone_rules,
              token_value_shapes, binary_blob_scanned, annotated_tag_scanned, allowed_forms_pass, no_match_text_in_output, usage_exit_2):
        try:
            t()
        except AssertionError as e:
            print(f"FAIL {t.__name__}: {e}")
            sys.exit(1)
        print(f"ok {t.__name__}")


if __name__ == "__main__":
    main()
