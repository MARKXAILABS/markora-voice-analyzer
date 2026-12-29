#!/usr/bin/env python3
"""Red/green self-test of scripts/privacy-scan.sh and tools/privacy-files.sh on throwaway repos (D-22).
Run: python3 -I scripts/test_privacy_scan.py

Every planted value is assembled at run time from pieces, so this file never matches the scan itself.
"""
import atexit
import hashlib
import os
import re
import shutil
import subprocess
import sys
import tempfile

SCAN = os.path.join(os.path.dirname(os.path.abspath(__file__)), "privacy-scan.sh")
FILES = os.path.join(os.path.dirname(SCAN), os.pardir, "tools", "privacy-files.sh")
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


# tools/privacy-files.sh: the same patterns over what a branch changed, committed or not.

def branch(base=None):
    """A repo whose first commit is origin/main; what comes after it is the branch."""
    d = repo()
    commit(d, base or {"old.md": "old\n"})
    git(d, "update-ref", "refs/remotes/origin/main", "HEAD")
    return d


def put(d, files):
    for name, text in files.items():
        os.makedirs(os.path.dirname(os.path.join(d, name)), exist_ok=True)
        with open(os.path.join(d, name), "w") as f:
            f.write(text)


def expect_files(d, rc, *lines, tool=FILES, args=(), cwd=None):
    """Runs the tool in d: its exit code and, for 0 and 1, exactly these lines."""
    p = subprocess.run(["bash", tool, *args], cwd=cwd or d, env=ENV, capture_output=True, text=True)
    out = p.stdout + p.stderr
    assert not [v for v in PLANTED if v in out], "planted value in the output"
    assert p.returncode == rc, f"exit {p.returncode}, want {rc}:\n{out}"
    if rc == 2:
        assert p.stderr.startswith("privacy-files: ") and not p.stdout, out
    else:
        assert p.stdout.splitlines() == list(lines) and not p.stderr, f"want {lines}:\n{out}"
    return out


def changed_files_see_untracked():
    d = branch({"old.md": "in main already: " + EMAIL + "\n", ".gitignore": "build/\n"})
    put(d, {"docs/evidence/a.md": "x\nsee " + HOME_PATH + "/x\n", "build/log.txt": EMAIL + "\n"})
    hit = ["HIT home files:docs/evidence/a.md:2", "PRIVACY-FILES hits=1 files=1"]
    expect_files(d, 1, *hit)
    expect_files(d, 1, *hit, cwd=os.path.join(d, "docs"))  # the whole repo, from any folder
    put(d, {"docs/evidence/a.md": "x\nsee /Users/<name>/x\n"})
    expect_files(d, 0, "PRIVACY-FILES hits=0 files=1")


def changed_files_see_committed():
    d = branch({"old.md": "old\n", "both.md": "b\n", ".gitignore": "*.log\n"})
    commit(d, {"done.md": "mail " + EMAIL + "\n"})
    put(d, {"staged.md": "x\n" + HOME_PATH + "\n", "both.md": "b\n" + EMAIL + "\n", "forced.log": "f\n"})
    git(d, "add", "staged.md", "both.md")
    git(d, "add", "-f", "forced.log")
    put(d, {"both.md": "b\n",  # clean on disk, the staged copy is not
            "old.md": "old\ncall " + PHONE_BARE + "\n",  # changed, not staged
            "forced.log": "f\n" + EMAIL + "\n"})  # tracked although its name is ignored
    expect_files(d, 1, "HIT email files:both.md:2", "HIT email files:done.md:1", "HIT email files:forced.log:2",
                 "HIT home files:staged.md:2", "HIT phone-in files:old.md:2", "PRIVACY-FILES hits=5 files=5")


def changed_files_use_the_same_patterns():
    long = "Ab1" * 12
    values = [("home", HOME_PATH), ("home", HOME_LOWER), ("home", HOME_WIN), ("email", EMAIL),
              ("phone-in", PHONE_IN), ("phone-in", PHONE_BARE), ("phone-in", PHONE_TRUNK0), ("phone-in", PHONE_91),
              ("phone-in", PHONE_334), ("phone-intl", PHONE_INTL), ("phone-intl", PHONE_US), ("token", TOKEN),
              ("token", "Bear" + "er " + long), ("token", "ey" + "J" + long + "." + long),
              ("token", "X-Amz-" + "Credential=" + long), ("token", "Signa" + "ture=" + long), ("token", "Tok" + "en " + long)]
    d = branch()
    put(d, {"values.txt": "".join("v " + v + "\n" for _, v in values)})
    git(d, "add", "values.txt")
    want = {f"HIT {c} files:values.txt:{n}" for n, (c, _) in enumerate(values, 1)}
    want.add("HIT phone-intl files:values.txt:5")  # an Indian number with its country code belongs to both classes
    _, whole = scan(d)  # the scan of the whole repo, on the same tree
    assert {ln.replace(" worktree:", " files:") for ln in whole.splitlines() if " worktree:" in ln} == want, whole
    expect_files(d, 1, *sorted(want), f"PRIVACY-FILES hits={len(want)} files=1")

    review = ".planning/phases/01-proof-gates-and-scaffold/01-REVIEW.md"
    phones = "\n".join([PHONE_BARE, PHONE_IN, PHONE_US]) + "\n"
    d = branch()
    put(d, {"ok.md": "\n".join(["/Users/Shared/x", "/users/access-token", "/users/MARKXAILABS/x", "1+t@users.noreply.github.com",
                                "noreply@github.com", "noreply@anthropic.com", "a@example.com", "b@example.org",
                                "c@example.net"]) + "\n", review: phones})
    git(d, "add", "ok.md", review)
    assert " worktree:" not in scan(d)[1]
    expect_files(d, 0, "PRIVACY-FILES hits=0 files=2")
    put(d, {"other.md": phones})  # allowed in that one file only
    expect_files(d, 1, "HIT phone-in files:other.md:1", "HIT phone-in files:other.md:2", "HIT phone-intl files:other.md:2",
                 "HIT phone-intl files:other.md:3", "PRIVACY-FILES hits=4 files=3")


def changed_files_refuse_without_patterns():
    d = branch()
    put(d, {"a.md": EMAIL + "\n"})
    with open(SCAN) as f:
        real = f.read()
    gone = re.sub(r"(?m)^    email\) .*\n", "", real)
    assert gone != real
    copy = tempfile.mkdtemp(dir=TMP)
    tool = os.path.join(copy, "tools", "privacy-files.sh")
    put(copy, {"tools/privacy-files.sh": open(FILES).read()})
    expect_files(d, 2, tool=tool)  # no scan script beside it
    for broken in ("#!/usr/bin/env bash\n", real.replace("CLASSES=", "GROUPS_="), real.replace("patterns()", "patterns2()"),
                   real.replace("report()", "report2()"), gone):
        put(copy, {"scripts/privacy-scan.sh": broken})
        expect_files(d, 2, tool=tool)
    put(copy, {"scripts/privacy-scan.sh": real})
    expect_files(d, 1, "HIT email files:a.md:1", "PRIVACY-FILES hits=1 files=1", tool=tool)


def changed_files_refuse_without_files():
    expect_files(branch(), 2)  # nothing changed: a gate that read nothing must not pass
    d = branch({"old.md": "old\n", "gone.md": "x\n"})
    commit(d, {}, delete=["gone.md"])
    expect_files(d, 2)  # a removal leaves nothing to read
    d = repo()
    commit(d, {"a.md": "a\n"})
    put(d, {"b.md": "b\n"})
    expect_files(d, 2)  # no origin/main, so no merge base
    expect_files(tempfile.mkdtemp(dir=TMP), 2)  # not a repo
    d = branch()
    put(d, {"b.md": "b\n"})
    expect_files(d, 2, args=["extra"])


def main():
    for t in (clean_repo_passes, home_in_past_commit_fails, home_in_message_fails, email_rules, phone_rules,
              token_value_shapes, binary_blob_scanned, annotated_tag_scanned, allowed_forms_pass, no_match_text_in_output, usage_exit_2,
              changed_files_see_untracked, changed_files_see_committed, changed_files_use_the_same_patterns,
              changed_files_refuse_without_patterns, changed_files_refuse_without_files):
        try:
            t()
        except AssertionError as e:
            print(f"FAIL {t.__name__}: {e}")
            sys.exit(1)
        print(f"ok {t.__name__}")


if __name__ == "__main__":
    main()
