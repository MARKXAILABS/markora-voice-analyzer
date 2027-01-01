"""Self-check for session.sh on a fake phone and a fake Mac: made-up databases, a fake adb, a fake scripts/gw. No phone, no app, no Gradle.
Runs through the Python command of #c-12-gates. Prints `ok <name>` per case and ends non-zero at the first failure.

The fake phone is a folder. Its adb runs the shell line it is given in that folder, so the script's own quoting is tested too. `am instrument`
ends with 0 whatever its tests did, as the real one does."""
import contextlib
import hashlib
import importlib.util
import json
import os
import re
import shutil
import sqlite3
import struct
import subprocess
import sys
import tempfile
import time
from pathlib import Path

sys.dont_write_bytecode = True
HERE = Path(__file__).resolve().parent
ROOT = HERE.parent.parent


def load(name):
    spec = importlib.util.spec_from_file_location(name, HERE / f"{name}.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


windows = load("test_score_windows")  # makes databases with the app's own tables
shape = load("plaud_shape")

PKG = "com.markxailabs.markora"
SERIAL = "FAKE0SERIAL7"
MARK = "zorblax"  # in every title, name and text
SUITES = ("player.SkipSilenceTest", "player.PlaybackServiceTest", "perf.TranscriptPerfTest", "work.WakeScheduleTest")
STEPS = ["backup-mac", "mac-build", "quit-facts", "score", "mac-facts", "backup-fold", "fold-install", "fold-perf-file", "fold-suites", "fold-facts"]
MAC, FOLD, D21 = "operator-mac.md", "operator-fold.md", "d21-real.md"
HOURS_30 = 30 * 3600 * 48_000
SIDES = ("vault.db", "vault.db-wal", "vault.db-shm")

FAKE = r'''
import hashlib, os, re, shutil, sqlite3, subprocess, sys, time
from pathlib import Path
B = Path(os.environ["BENCH"]); DATA = B / "phone" / "data"; PKG = "com.markxailabs.markora"
name, args = Path(sys.argv[0]).name, sys.argv[1:]
def knob(k):
    p = B / "state" / k
    return p.read_text() if p.exists() else ""
def log(line):
    with open(B / "state" / "log", "a") as f: f.write(line + "\n")
def done(text="", code=0):
    sys.stdout.write(text); sys.stdout.flush(); os._exit(code)

def app_writes():
    """The app comes up between two reads, saves a row, folds its side file in and is stopped again."""
    con = sqlite3.connect(DATA / "files" / "vault.db")
    con.execute("UPDATE recording SET missedListCount = missedListCount + 1"); con.commit()
    con.execute("PRAGMA wal_checkpoint(TRUNCATE)").fetchall()
    return con  # open until this process ends, so the side files stay

def adb():
    log("adb " + " ".join(args))
    phones = knob("phones").split()
    if args == ["devices"]: done("List of devices attached\n" + "".join(f"{p}\tdevice\n" for p in phones) + "\n")
    rest = args
    if args[0] == "-s":
        if args[1] not in phones: done(f"adb: device '{args[1]}' not found\n", 1)
        rest = args[2:]
    elif len(phones) != 1: done("adb: more than one device/emulator\n", 1)
    if rest[0] == "install":
        if knob("conflict"): done(f"adb: failed to install {B}/x.apk: Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE: Existing package signatures do not match]\n", 1)
        if knob("old_adb"): done("Performing Streamed Install\nFailure [INSTALL_FAILED_INSUFFICIENT_STORAGE]\n", 0)
        done("Performing Streamed Install\nSuccess\n")
    line = " ".join(a for a in rest[1:] if a != "-T")
    con = None
    read = re.search(r"cat files/(\S+)", line)
    if read and knob("app_returns") == read[1]:
        (B / "state" / "app_returns").unlink(); con = app_writes()
    if read and knob("torn") == read[1]:
        whole = (DATA / "files" / read[1]).read_bytes()
        sys.stdout.buffer.write(whole[:len(whole) // 2]); sys.stdout.flush(); os._exit(0)
    if "cat > cache/" in line and knob("phone_full"):
        line = line.replace("cat > cache/", "head -c 100 > cache/")
    env = {**os.environ, "PATH": f"{B}/phonebin:/usr/bin:/bin:/usr/sbin:/sbin"}
    r = subprocess.run(["/bin/sh", "-c", line], env=env, cwd=B / "phone", stderr=subprocess.STDOUT if rest[0] == "exec-out" else None)
    sys.stdout.flush(); os._exit(0 if rest[0] == "exec-out" else r.returncode)

def run_as():
    if args[0] != PKG: done("run-as: unknown package\n", 1)
    os.chdir(DATA); os.execvp(args[1], args[1:])

def am():
    if args[0] == "force-stop": done()
    suite, _, one = args[args.index("-e") + 2].partition("#")
    short = suite.removeprefix(PKG + "."); mode = knob("suite_" + short.split(".")[1])
    source = (B / "repo/androidApp/src/androidTest/kotlin/com/markxailabs/markora" / (short.replace(".", "/") + ".kt")).read_text()
    cases = [one] if one else re.findall(r"^    @Test\n    fun (\w+)", source, re.M)
    if mode == "missing": cases = cases[1:]
    if mode == "not_there": done(f"INSTRUMENTATION_STATUS: Error=Unable to find instrumentation info\nINSTRUMENTATION_STATUS_CODE: -1\nINSTRUMENTATION_FAILED: {PKG}.test/x\n")
    if mode == "zero": done("INSTRUMENTATION_RESULT: stream=\n\nTime: 0\n\nOK (0 tests)\n\n\nINSTRUMENTATION_CODE: -1\n")
    if short.startswith("perf.") and mode != "crash":
        started = knob("perf_time") or time.strftime("%Y-%m-%dT%H:%M:%S.123Z", time.gmtime())
        size = (DATA / "cache" / "audio-30h.ogg").stat().st_size
        rows = ["first_text_ms: 400 worst=900 target=1000 met=yes", "tap_hour29_ms: 350 worst=500 target=300 met=no", "find_ms: 800 worst=900", "line_recompositions: 0 target=0 met=yes",
                "late_frames_pct: 0.50 frames=3000 late=15 lost=0 target=1 met=yes", f"load_30h_file_ms: {size} target=3000 met={'yes' if size <= 3000 else 'no'}", "reader_memory_mb: 90"]
        if one: rows = rows[5:6]; shutil.copy(DATA / "cache" / "audio-30h.ogg", B / "state" / "timed.ogg")
        if mode == "six": rows = rows[:6]
        (DATA / "cache" / "perf-result.txt").write_text("\n".join([started] + ["PROOF " + r for r in rows]) + "\n")
    out = ""
    for n, case in enumerate(cases, 1):
        head = f"INSTRUMENTATION_STATUS: class={suite}\nINSTRUMENTATION_STATUS: current={n}\nINSTRUMENTATION_STATUS: id=AndroidJUnitRunner\nINSTRUMENTATION_STATUS: numtests={len(cases)}\nINSTRUMENTATION_STATUS: test={case}\n"
        out += head + "INSTRUMENTATION_STATUS_CODE: 1\n"
        if n == len(cases) and mode == "crash": done(out + "INSTRUMENTATION_RESULT: shortMsg=Process crashed.\nINSTRUMENTATION_CODE: 0\n")
        if n == len(cases) and mode == "cut": done(out)
        code = {"failure": -2, "skipped": -3, "assumed": -4}.get(mode, 0) if n == 1 else 0
        out += head + ("INSTRUMENTATION_STATUS: stack=java.lang.AssertionError: zorblax\n" if code == -2 else "") + f"INSTRUMENTATION_STATUS_CODE: {code}\n"
    end = f"FAILURES!!!\nTests run: {len(cases)},  Failures: 1" if mode in ("failure", "only_words") else f"OK ({len(cases)} tests)"
    done(out + f"INSTRUMENTATION_RESULT: stream=\n\nTime: 1.2\n\n{end}\n\n\nINSTRUMENTATION_CODE: {0 if mode == 'only_code' else -1}\n")

def gw():
    log("gw " + " ".join(args) + " | " + os.environ.get("JAVA_TOOL_OPTIONS", ""))
    print(f"some Gradle noise about {B}")
    if knob("gw_fails"): sys.exit(1)
    def put(path, text):
        p = B / "repo" / path; p.parent.mkdir(parents=True, exist_ok=True); p.write_text(text)
    for a in args:
        if "createDistributable" in a: put("desktopApp/build/compose/binaries/main/app/Markora.app/Contents/x", "x")
        if a.endswith("assembleDebug"): put("androidApp/build/outputs/apk/debug/androidApp-debug.apk", "app")
        if a.endswith("assembleDebugAndroidTest"): put("androidApp/build/outputs/apk/androidTest/debug/androidApp-debug-androidTest.apk", "tests")
        if "TranscriptBudgetTest" in a and not knob("no_perf"):
            put("shared/build/perf/vault.db", "made-up transcript"); put("shared/build/perf/audio-30h.ogg", "made-up sound" * 9)
    if knob("app_during_build"):
        con = sqlite3.connect(Path(os.environ["HOME"]) / "Library/Application Support" / PKG / "vault.db")
        con.execute("UPDATE recording SET missedListCount = missedListCount + 1"); con.commit(); con.close()

def uv():
    log("uv " + " ".join(args)); os.execv(sys.executable, [sys.executable] + args[args.index("python") + 1:])

def sqlite3_():
    if knob("old_copy") and ".backup" in args[-1]:
        shutil.copy(B / "state" / "old.db", re.search(r"'(.*)'", args[-1])[1]); done()
    os.execv(knob("sqlite3"), [knob("sqlite3")] + args)

if name == "adb": adb()
elif name == "run-as": run_as()
elif name == "am": am()
elif name == "gw": gw()
elif name == "uv": uv()
elif name == "sqlite3": sqlite3_()
elif name == "pidof": done(knob("alive") and "4711\n", 0 if knob("alive") else 1)
elif name == "pgrep": done(knob("mac_app") and "4712\n", 0 if knob("mac_app") == args[-1] else 1)
elif name == "lsof": done(knob("held") and "4713\n", 0 if knob("held") else 1)
elif name == "getprop": done(("1" if knob("emulator") else "") + "\n")
elif name == "sha256sum": done("".join(f"{hashlib.sha256(Path(a).read_bytes()).hexdigest()}  {a}\n" for a in args))
elif name == "dumpsys":
    done("  mWakefulness=" + (knob("asleep") and "Asleep" or "Awake") + "\n" if args[0] == "power" else "  isKeyguardShowing=" + ("true" if knob("locked") else "false") + "\n")
'''


def put(con, table, **values):
    """One row; a column that must have a value and is not named gets one."""
    for _, column, kind, required, default, key in con.execute(f"PRAGMA table_info({table})").fetchall():
        if column not in values and (required or key) and default is None:
            values[column] = {"INTEGER": 1, "BLOB": b"\1"}.get(kind, f"{MARK}-{column}")
    con.execute(f"INSERT INTO {table} ({','.join(values)}) VALUES ({','.join('?' * len(values))})", list(values.values()))


def recording(con, rid, safe=True):
    sha = hashlib.sha256(rid.encode()).hexdigest()
    put(con, "audio_blob", sha256=sha, localLostAtMs=None if safe else 5)
    put(con, "recording", id=rid, sourceKey=rid, title=f"{MARK} title", audioSha256=sha)


@contextlib.contextmanager
def library(folder, version=1, rows=("a", "b", "c"), late=("d",)):
    """A vault whose [late] rows are only in the side file, as an app leaves it that was stopped. Yields the open connection."""
    with tempfile.TemporaryDirectory() as d:
        con = sqlite3.connect(Path(d) / "vault.db")
        tables = json.loads((windows.SCHEMA.parent / f"{version}.json").read_text())["database"]["entities"]
        for t in tables:
            con.execute(t["createSql"].replace("${TABLE_NAME}", t["tableName"]))
        con.execute(f"PRAGMA user_version = {version}")
        put(con, "recording", id="not-here", title=f"{MARK} title")  # its audio never came
        for rid in rows:
            recording(con, rid)
        con.commit()
        con.execute("PRAGMA journal_mode = WAL").fetchall()
        con.execute("PRAGMA wal_autocheckpoint = 0").fetchall()
        for rid in late:
            recording(con, rid)
        yield con
        con.commit()
        folder.mkdir(parents=True, exist_ok=True)
        for name in SIDES:
            (folder / name).unlink(missing_ok=True)
            if (Path(d) / name).exists():
                shutil.copy(Path(d) / name, folder / name)
        con.close()


def transcribed(con):
    """Recording `a` has three finished runs; the third was asked for after an edit and a name, and shows both."""
    put(con, "speaker", id="s1", recordingId="a", name=f"{MARK} name", nameHlc=windows.stamp(310))
    put(con, "transcript_edit", id="e1", recordingId="a", startMs=1000, endMs=2000, afterText=f"{MARK} fixed", hlc=windows.stamp(300), revokedHlc=None)
    for n, at in enumerate((100, 200, 400), 1):
        run = f"run{n}"
        put(con, "transcript", id=run, recordingId="a", deviceId="mac", createdAtMs=at, completedAtMs=at + 50, activeHlc=windows.stamp(at))
        put(con, "job", kind="TRANSCRIBE", id=f"job{n}", recordingId="a", dedupeKey=run, state="DONE")
        for i in (0, 1):
            put(con, "transcript_chunk", transcriptId=run, idx=i, payloadKey=f"{run}-{i}")
            request(con, f"{run}-{i}", at, at + 10 + i)
        put(con, "transcript_segment", id=n, transcriptId=run, idx=0, startMs=900, endMs=3000, speakerId="s1", text=f"so {MARK} fixed it")


def request(con, key, started, ended, state="DONE", rid=None):
    put(con, "provider_request", id=rid or f"{key}-{started}", recordingId="a", deviceId="mac", payloadKey=key, state=state, startedAtMs=started, endedAtMs=ended, resubmitOfId=None)


class Bench:
    def __init__(self, tmp):
        self.tmp, self.repo, self.state, self.data = tmp, tmp / "repo", tmp / "state", tmp / "phone" / "data"
        self.home = tmp / "home"
        self.vault = self.home / "Library" / "Application Support" / PKG
        self.private = self.home / "Markora-private" / "phase3"
        for d in (self.repo / "tools" / "proof", self.repo / "scripts", self.state, self.data / "files", self.data / "cache", tmp / "sdk" / "platform-tools", tmp / "bin", tmp / "phonebin"):
            d.mkdir(parents=True)
        for f in ("tools/proof/session.sh", "tools/proof/score_windows.py", "tools/proof/plaud_shape.py", "tools/evidence.sh", "tools/evidence-block.sh", "tools/secret-shape-count.sh", "gradle.properties", ".gitignore",
                  *(f"androidApp/src/androidTest/kotlin/com/markxailabs/markora/{s.replace('.', '/')}.kt" for s in SUITES)):
            (self.repo / f).parent.mkdir(parents=True, exist_ok=True)
            shutil.copy(ROOT / f, self.repo / f)
        (self.repo / "tools" / "stt-eval").symlink_to(ROOT / "tools" / "stt-eval")
        fake = tmp / "fake.py"
        fake.write_text(f"#!{sys.executable} -I\n{FAKE}")
        fake.chmod(0o755)
        for at, names in ((tmp / "bin", ("uv", "pgrep", "lsof", "sqlite3")), (tmp / "phonebin", ("run-as", "am", "pidof", "dumpsys", "getprop", "sha256sum")),
                          (tmp / "sdk" / "platform-tools", ("adb",)), (self.repo / "scripts", ("gw",))):
            for n in names:
                (at / n).symlink_to(fake)
        (self.repo / "local.properties").write_text(f"sdk.dir={tmp / 'sdk'}\n")
        self.set("phones", SERIAL)
        self.set("sqlite3", shutil.which("sqlite3"))
        self.env = {"PATH": f"{tmp / 'bin'}:/usr/bin:/bin:/usr/sbin:/sbin", "HOME": str(self.home), "BENCH": str(tmp)}
        for g in (["init", "-q"], ["add", "-A"], ["-c", "user.name=t", "-c", "user.email=none", "commit", "-qm", "t"]):
            subprocess.run(["git", *g], cwd=self.repo, env=self.env, check=True, capture_output=True)
        with library(self.data / "files"), library(self.vault):
            pass

    def set(self, knob, text="1"):
        (self.state / knob).write_text(text)

    def unset(self, *knobs):
        for k in knobs:
            (self.state / k).unlink(missing_ok=True)

    def run(self, *args):
        r = subprocess.run(["bash", str(self.repo / "tools/proof/session.sh"), *args], cwd=self.tmp, env=self.env, capture_output=True, text=True, stdin=subprocess.DEVNULL)
        out = r.stdout + r.stderr
        self.personal(out, args[0])
        return r.returncode, out

    def personal(self, text, where):
        for word in (SERIAL, MARK, str(self.tmp), "Markora-private"):
            assert word not in text, (where, word, text)

    def ok(self, *args):
        code, out = self.run(*args)
        assert code == 0, (args, code, out, self.errors())
        return out

    def no(self, word, *args):
        """The step fails and says [word]. Nothing is stuck after it."""
        code, out = self.run(*args)
        assert code != 0, f"{args} passed, and should have said {word!r}: {out}"
        assert word in out, (args, word, out, self.errors())
        assert not (self.private / "session" / "lock").exists()
        return out

    def errors(self):
        log = self.private / "session" / "session.log"
        return log.read_text()[-1500:] if log.exists() else ""

    def log(self):
        p = self.state / "log"
        return p.read_text().splitlines() if p.exists() else []

    def evidence(self, file):
        p = self.repo / ".planning/phases/03-transcription/evidence/raw" / file
        return p.read_text() if p.exists() else ""

    def block(self, file, claim):
        r = subprocess.run(["bash", str(self.repo / "tools/evidence-block.sh"), str(self.repo / ".planning/phases/03-transcription/evidence/raw" / file), claim], capture_output=True, text=True)
        self.personal(r.stdout, claim)
        return r.stdout.splitlines()

    def facts(self, file, claim):
        return dict(line.removeprefix("PROOF ").split(": ", 1) for line in self.block(file, claim) if line.startswith("PROOF "))

    def to_suites(self):
        for s in ("backup-fold", "fold-install", "fold-perf-file"):
            self.ok(s)
        return self

    def copies(self, device):
        return sorted((self.private / "session" / device).glob("2*"))

    def phone_vault(self):
        return {n: (self.data / "files" / n).read_bytes() for n in SIDES}


def suite_line(b, suite):
    return b.facts(FOLD, "Fold suites")[f"suite {suite}"]


def red_suites(b, *modes):
    """Each mode in each suite is red, and the suites beside it are still run and told."""
    for n, mode in enumerate(modes):
        suite = SUITES[n % len(SUITES)]
        knob = "suite_" + suite.split(".")[1]
        b.set(knob, mode)
        b.no("result=failed", "fold-suites")
        assert suite_line(b, suite).endswith("result=failed"), (mode, suite_line(b, suite))
        others = [suite_line(b, s) for s in SUITES if s != suite]
        assert all(o.endswith(" result=ok") for o in others), (mode, others)
        assert b.block(FOLD, "Fold suites")[-1] != "EXIT=0"
        b.unset(knob)


def adb_comes_from_sdk_dir(b):
    assert not shutil.which("adb", path=b.env["PATH"])
    b.ok("backup-fold")
    (b.repo / "local.properties").write_text(f"sdk.dir={b.tmp / 'nowhere'}\n")
    b.no("platform-tools/adb", "backup-fold")
    (b.repo / "local.properties").write_text("something=else\n")
    b.no("sdk.dir", "backup-fold")
    (b.repo / "local.properties").unlink()
    b.no("sdk.dir", "backup-fold")


def suites_green(b):
    b.to_suites()
    before = time.strftime("%Y-%m-%dT%H:%M:%S", time.gmtime())
    b.ok("fold-suites")
    want = {s: len(re.findall(r"^\s*@Test\b", (b.repo / f"androidApp/src/androidTest/kotlin/com/markxailabs/markora/{s.replace('.', '/')}.kt").read_text(), re.M)) for s in SUITES}
    assert want["perf.TranscriptPerfTest"] == 7, "fold-facts and the gate of 03-24 ask for seven numbers"
    assert [suite_line(b, s) for s in SUITES] == [f"tests={want[s]} result=ok" for s in SUITES], b.block(FOLD, "Fold suites")
    assert b.facts(FOLD, "Fold suites")["perf_result_started"] >= before
    b.set("asleep")
    b.no("unlock", "fold-suites")
    b.unset("asleep")
    b.set("locked")
    b.no("unlock", "fold-suites")
    b.unset("locked")
    (b.data / "cache" / "audio-30h.ogg").write_text("another one")
    b.no("fold-perf-file", "fold-suites")


def suite_failure_fails(b):
    red_suites(b.to_suites(), "failure", "failure", "only_words", "failure")


def suite_crash_fails(b):
    red_suites(b.to_suites(), "crash", "not_there", "cut", "crash", "only_code")


def zero_tests_fails(b):
    red_suites(b.to_suites(), "zero", "zero", "zero", "zero")


def skipped_case_fails(b):
    red_suites(b.to_suites(), "skipped", "assumed", "skipped", "assumed")


def missing_case_fails(b):
    red_suites(b.to_suites(), "missing", "missing", "missing")


def backup_takes_all_three_files(b):
    there = b.phone_vault()
    b.ok("backup-fold")
    f = b.facts(FOLD, "Fold backup")
    # Four are safe, and one of them stands only in the side file.
    assert (f["backup_files_match"], f["backup_integrity"], f["backup_version"], f["backup_recordings"], f["backup_safe"]) == ("yes", "ok", "1", "5", "4"), f
    [copy] = b.copies("fold")
    assert {n: (copy / n).read_bytes() for n in SIDES} == there, "the set that is kept is not the phone's"
    assert b.phone_vault() == there
    # An app that closed its library leaves one file.
    for n in SIDES[1:]:
        (b.data / "files" / n).unlink()
    b.ok("backup-fold")
    assert b.facts(FOLD, "Fold backup")["backup_safe"] == "3"
    assert len(b.copies("fold")) == 2, "an older copy was written over"
    # A side file that SQLite passes over, because it does not belong to the library beside it.
    (b.data / "files" / "vault.db-wal").write_bytes(b"x" * 9000)
    b.no("side file", "backup-fold")


def backup_after_force_stop(b):
    b.ok("backup-fold")
    lines = b.log()
    stop, read = (next(i for i, line in enumerate(lines) if what in line) for what in (f"am force-stop {PKG}", "cat files/"))
    assert stop < read, lines
    b.set("alive")
    b.no("running", "backup-fold")
    b.unset("alive")
    # Android starts the app again after the stop. It saves something and folds the side file in, while the copy is being made.
    for name in SIDES:
        b.set("app_returns", name)
        b.no("backup_files_match: no", "backup-fold")
        b.no("backup-fold", "fold-install")


def torn_copy_fails(b):
    b.ok("backup-fold")
    for name in SIDES:
        b.set("torn", name)
        b.no("backup_files_match: no", "backup-fold")
        assert b.block(FOLD, "Fold backup")[-1] != "EXIT=0"
        b.unset("torn")
        b.no("backup-fold", "fold-install")  # the good copy from before does not count any more
    assert not any(" install " in line for line in b.log())


def backup_wrong_version_fails(b):
    with library(b.data / "files", version=2), library(b.vault, version=2):
        pass
    b.no("backup_version: 2", "backup-fold")
    b.no("backup_version: 2", "backup-mac")
    with library(b.data / "files", rows=(), late=()), library(b.vault, rows=(), late=()):
        pass
    b.no("backup_safe: 0", "backup-fold")
    b.no("backup_safe: 0", "backup-mac")
    with library(b.data / "files", late=()), library(b.vault, late=()):
        pass
    for folder, step in ((b.data / "files", "backup-fold"), (b.vault, "backup-mac")):
        # The page of another table is damaged. Every recording can still be counted.
        with contextlib.closing(sqlite3.connect(f"file:{folder / 'vault.db'}?immutable=1", uri=True)) as con:
            [[page, size]] = con.execute("SELECT rootpage, (SELECT page_size FROM pragma_page_size) FROM sqlite_master WHERE name = 'folder'")
        raw = bytearray((folder / "vault.db").read_bytes())
        raw[(page - 1) * size:page * size] = b"\7" * size
        (folder / "vault.db").write_bytes(raw)
        b.no("backup_integrity: damaged", step)
    b.no("backup-fold", "fold-install")
    b.no("backup-mac", "mac-build")


def install_refused_without_backup(b):
    def refused(word):
        before = len(b.log())
        b.no(word, "fold-install")
        assert not any(" install " in line for line in b.log()[before:]), b.log()[before:]

    refused("backup-fold")
    b.ok("backup-fold")
    # The app ran after the copy: the newest rows are not in it.
    con = sqlite3.connect(b.data / "files" / "vault.db")
    con.execute("UPDATE recording SET missedListCount = 9")
    con.commit()
    con.close()
    refused("backup-fold")
    b.ok("backup-fold")
    kept = b.copies("fold")[-1] / "vault.db"
    whole = kept.read_bytes()
    kept.write_bytes(whole[:-1])
    refused("backup-fold")
    kept.write_bytes(whole)
    b.set("phones", "ANOTHER1")
    refused("another phone")
    b.set("phones", SERIAL)
    b.set("alive")
    refused("running")
    b.unset("alive")
    (b.repo / "gradle.properties").write_text((b.repo / "gradle.properties").read_text() + "# changed\n")
    refused("not committed")
    subprocess.run(["git", "checkout", "-q", "gradle.properties"], cwd=b.repo, check=True)
    b.set("conflict")
    assert "signature" in b.no("signature", "fold-install")
    assert sum(" install " in line for line in b.log()) == 1, "the second file was tried after the first was refused"
    b.unset("conflict")
    b.set("old_adb")  # says Failure and ends with 0
    b.no("INSTALL_FAILED_INSUFFICIENT_STORAGE", "fold-install")
    b.unset("old_adb")
    b.ok("fold-install")
    # The new version has opened the library. Installing again is safe, and the one copy of version 1 stays the one that counts.
    with library(b.data / "files", version=2):
        pass
    b.ok("fold-install")
    there, blocks = b.copies("fold"), b.evidence(FOLD)
    b.no("already", "backup-fold")
    assert b.copies("fold") == there and b.evidence(FOLD) == blocks
    b.ok("fold-install")


def perf_file_missing_is_rebuilt_or_fails(b):
    b.ok("backup-fold")
    b.no("fold-install", "fold-perf-file")
    b.ok("fold-install")
    b.set("no_perf")
    b.no("is not there", "fold-perf-file")
    b.unset("no_perf")
    b.ok("fold-perf-file")
    for name in ("vault.db", "audio-30h.ogg"):
        assert (b.data / "cache" / name).read_bytes() == (b.repo / "shared/build/perf" / name).read_bytes()
    last = [i for i, line in enumerate(b.log()) if "TranscriptBudgetTest" in line][-1]
    assert ":shared:jvmTest" in b.log()[last] and "UIElement=true" in b.log()[last], b.log()[last]
    assert sum("cat > cache/" in line for line in b.log()[last:]) == 2, "the files were not put there after they were made"
    assert "MEASUREMENT UNAVAILABLE" in "\n".join(b.block(FOLD, "Fold files"))
    # A run that was killed leaves a side file, and SQLite would read it into the new library.
    (b.data / "cache" / "vault.db-wal").write_text("left over")
    b.ok("fold-perf-file")
    assert (b.data / "cache" / "vault.db-wal").read_bytes() == b""
    b.set("phone_full")
    b.no("cache", "fold-perf-file")


def old_perf_result_refused(b):
    b.to_suites()
    b.no("fold-suites", "fold-facts")
    b.set("perf_time", "2026-12-31T10:00:00.5Z")
    b.no("perf_result_started", "fold-suites")
    b.unset("perf_time")
    b.ok("fold-suites")
    with library(b.data / "files", version=2) as con:
        transcribed(con)
    b.ok("fold-facts")
    f = b.facts(FOLD, "Fold facts")
    assert (f["tap_hour29_ms"], f["find_ms"]) == ("350 worst=500 target=300 met=no", "800 worst=900"), f
    good = (b.data / "cache" / "perf-result.txt").read_text()
    for bad, word in ((good.replace(good[:10], "2026-12-31", 1), "older"), (good.split("\n", 1)[1], "older"), (good.replace("PROOF find_ms", "PROOF lost_ms"), "find_ms"),
                      (good + f"PROOF {MARK}\n{MARK}\n", "seven"), ("", "older")):
        (b.data / "cache" / "perf-result.txt").write_text(bad)
        b.no(word, "fold-facts")
    (b.data / "cache" / "perf-result.txt").write_text(good)
    with contextlib.closing(sqlite3.connect(b.data / "files" / "vault.db")) as con, con:
        con.execute("UPDATE transcript SET completedAtMs = NULL WHERE id = 'run1'")
    b.no("runs_unfinished", "fold-facts")  # the app was left in the middle of it, and it never ended
    (b.data / "cache" / "perf-result.txt").unlink()
    b.no("older", "fold-facts")


def scored(b, chosen=None):
    """The Mac's library after the corrections of two windows. [chosen]: the run of the first one that was put on the screen after them."""
    right = [windows.token(i) for i in range(20)]
    first = windows.window(1, right, 4, 2, at=9)
    if chosen:
        first["runs"][chosen]["hlc"] = windows.stamp(21)
    for n in SIDES:
        (b.vault / n).unlink(missing_ok=True)
    windows.write(b.vault / "vault.db", [first, windows.window(2, right, 4, 2, shown="C3", at=1)])
    with contextlib.closing(sqlite3.connect(b.vault / "vault.db")) as con:
        con.execute("PRAGMA user_version = 2")


def score_uses_the_harness_python(b):
    b.no("backup-mac", "score", "1", "2")
    b.ok("backup-mac")
    scored(b)
    b.ok("score", "1", "2")
    [line] = [line for line in b.log() if line.startswith("uv ")]
    vault = b.vault / "vault.db"
    assert line == f"uv run --no-project --python 3.13 --with-requirements tools/stt-eval/requirements.txt python -I tools/proof/score_windows.py {vault} 1 2", line
    f = b.facts(D21, "D-21 two real windows")
    assert (f["windows"], f["reference"], f["c2_wer_skel_pct"]) == ("2", "corrected_run", "20.0000"), f
    with contextlib.closing(sqlite3.connect(vault)) as con:
        con.execute("PRAGMA journal_mode = WAL").fetchall()
    b.no("open the app", "score", "1", "2")  # the library of an app that is closed
    for bad in (("1",), ("1", "x"), ("1", "-2"), ("1", "2", "3")):
        assert re.search("minute.*Mixed.*Hindi", b.no("minute", "score", *bad)), "it does not say which minute is which"
    for chosen, word in (("C2", "REFERENCE_MOVED"), ("C3", "SAME_SETTING")):
        scored(b, chosen)
        b.no(word, "score", "1", "2")
        assert b.block(D21, "D-21 two real windows")[-1] == "EXIT=2"


def quit_facts_need_an_open_run(b):
    b.ok("backup-mac")
    b.no("quit-facts", "quit-facts")  # the new app has not run: there is no table of runs yet
    with library(b.vault, version=2) as con:
        transcribed(con)
    b.no("too late", "quit-facts")

    def running(state, requests):
        with library(b.vault, version=2) as con:
            transcribed(con)
            put(con, "transcript", id="open", recordingId="b", deviceId="mac", createdAtMs=500, completedAtMs=None, activeHlc=None)
            put(con, "job", kind="TRANSCRIBE", id="j", recordingId="b", dedupeKey="open", state=state, progressDone=1, progressTotal=3)
            for i, r in enumerate(requests):
                put(con, "transcript_chunk", transcriptId="open", idx=i, payloadKey=f"open-{i}")
                request(con, f"open-{i}", 510 + i, 520 if r == "DONE" else None, r)

    running("RUNNING", ("DONE", "SENT"))
    b.set("mac_app", "Markora")
    b.no("running", "quit-facts")
    b.unset("mac_app")
    b.ok("quit-facts")
    f = b.facts(MAC, "Quit during a run")
    assert (f["unfinished_at_quit"], f["parts_done_at_quit"]) == ("1", "1/3"), f
    running("RUNNING", ())
    b.ok("quit-facts")
    assert b.facts(MAC, "Quit during a run")["parts_done_at_quit"] == "0/3"
    running("QUEUED", ())  # it waits in the line, so nothing was cut
    b.no("too late", "quit-facts")


def facts_compare_each_recording(b):
    b.ok("backup-mac")

    def now(change=lambda con: None, rows=("a", "b", "c")):
        with library(b.vault, version=2, rows=rows) as con:
            transcribed(con)
            change(con)

    now()
    b.ok("mac-facts")
    f = b.facts(MAC, "Mac facts")
    want = {"safe_before": "4", "safe_after": "4", "safe_lost": "0", "recordings_lost": "0", "runs_done": "3", "runs_unfinished": "0", "runs_after_first_edit": "1",
            "parts_sent_twice_after_done": "0", "edits_kept": "1 of=1", "names_kept": "1 of=1", "parts": "6", "submissions": "6 done=6 failed=0 lost=0 open=0"}
    assert {k: f.get(k) for k in want} == want, f
    # As many are Safe as before, and one of them is not one of those.
    now(lambda con: (con.execute("UPDATE audio_blob SET localLostAtMs = 7 WHERE sha256 = (SELECT audioSha256 FROM recording WHERE id = 'b')"), recording(con, "new")))
    b.no("safe_lost: 1", "mac-facts")
    now(lambda con: recording(con, "new"), rows=("a", "b"))
    b.no("recordings_lost: 1", "mac-facts")
    # A lost answer that came in late, after its part had been sent again, is no fault. A part sent after it was paid is one.
    now(lambda con: request(con, "run1-0", 105, 120))
    b.ok("mac-facts")
    now(lambda con: request(con, "run1-0", 130, 140, "FAILED"))
    b.no("parts_sent_twice_after_done: 1", "mac-facts")
    for change, word in ((lambda con: con.execute("UPDATE transcript SET completedAtMs = NULL WHERE id = 'run1'"), "runs_unfinished"),
                         (lambda con: con.execute("UPDATE transcript SET createdAtMs = 250"), "runs_after_first_edit"),
                         (lambda con: con.execute("UPDATE transcript_segment SET text = 'gone' WHERE transcriptId = 'run3'"), "edits_kept"),
                         (lambda con: con.execute("UPDATE transcript_segment SET speakerId = NULL WHERE transcriptId = 'run3'"), "names_kept"),
                         # A name that was given in the newest run itself says nothing about what that run kept.
                         (lambda con: con.execute("UPDATE speaker SET nameHlc = ?", (windows.stamp(500),)), "names_kept")):
        now(change)
        assert "LOOK AT" not in b.no(f"NOT YET: {word}", "mac-facts"), "there is nothing here that a look could put right"


def what_was_not_found_is_looked_at(b):
    b.ok("backup-mac")

    def now(edits=0, names=0, late=0):
        """The newest run shows one correction and one name; [edits] and [names] more were made before it, and [late] names in it."""
        with library(b.vault, version=2) as con:
            transcribed(con)
            for i in range(edits):
                put(con, "transcript_edit", id=f"gone{i}", recordingId="a", startMs=1000, endMs=2000, afterText=f"{MARK} gone", hlc=windows.stamp(301 + i), revokedHlc=None)
            for i in range(names + late):
                put(con, "speaker", id=f"more{i}", recordingId="a", name=f"{MARK} name", nameHlc=windows.stamp(311 if i < names else 500))
            for i in range(names, names + late):
                put(con, "transcript_segment", id=10 + i, transcriptId="run3", idx=1 + i, startMs=9000, endMs=9500, speakerId=f"more{i}", text=MARK)

    now()
    assert "LOOK AT" not in b.ok("mac-facts")
    now(edits=39, names=2, late=1)
    b.ok("mac-facts")
    f, block = b.facts(MAC, "Mac facts"), b.block(MAC, "Mac facts")
    assert (f["edits_kept"], f["names_kept"], f["submissions"]) == ("1 of=40", "1 of=3", "6 done=6 failed=0 lost=0 open=0"), f
    attest = "MAC edits_not_found: 39 looked at, each is right on the screen (ATTESTED)"
    assert block[-3] == "LOOK AT: 39 edits" and block[-2].endswith(f": {attest}") and block[-1] == "EXIT=0", block[-4:]
    assert any(line.startswith("LOOK AT: 2 names") for line in block), block
    # The gate of 03-24 looks for that line as a whole one, and what the step prints stands in the same file: only the operator may write it.
    assert attest not in b.evidence(MAC).splitlines(), "the step attests for the operator"


def mac_copy_is_the_library(b):
    there = b.vault / "vault.db", b.vault / "vault.db-wal"
    before = [p.read_bytes() for p in there]
    b.no("backup-mac", "mac-build")
    for knob, value in (("mac_app", "Markora"), ("held", "1")):
        b.set(knob, value)
        b.no("running", "backup-mac")
        b.unset(knob)
    b.ok("backup-mac")
    assert [p.read_bytes() for p in there] == before, "the copy changed the library"
    f = b.facts(MAC, "Mac backup")
    assert (f["backup_same_content"], f["backup_integrity"], f["backup_version"], f["backup_recordings"], f["backup_safe"]) == ("yes", "ok", "1", "5", "4"), f
    b.ok("mac-build")
    assert any("gw :desktopApp:createDistributable | " in line and "UIElement=true" in line for line in b.log()), b.log()
    # A copy that is whole, and a day old.
    with library(b.tmp / "older", late=()):
        pass
    shutil.copy(b.tmp / "older" / "vault.db", b.state / "old.db")
    b.set("old_copy")
    b.no("backup_same_content: no", "backup-mac")
    b.no("backup-mac", "mac-build")
    b.unset("old_copy")
    b.ok("backup-mac")
    assert len(b.copies("mac")) == 3
    # The old app is started again, before the build or while it goes on.
    b.set("app_during_build")
    b.no("backup-mac", "mac-build")
    b.unset("app_during_build")
    b.no("backup-mac", "mac-build")
    b.ok("backup-mac")
    b.set("gw_fails")
    b.no("mac-build", "mac-build")
    b.unset("gw_fails")
    # The new app has opened the library: the copy of version 1 stays, and so does its block.
    with library(b.vault, version=2):
        pass
    there, blocks = b.copies("mac"), b.evidence(MAC)
    b.no("already", "backup-mac")
    assert b.copies("mac") == there and b.evidence(MAC) == blocks
    b.ok("mac-build")
    (there[-1] / "vault.db").write_bytes(b"")
    b.no("backup-mac", "mac-facts")


def one_phone_and_no_emulator(b):
    for phones, word in (("", "no phone"), (f"{SERIAL} OTHER1", "only the Fold"), (f"{SERIAL} emulator-5554", "only the Fold"), ("emulator-5554", "emulator")):
        b.set("phones", phones)
        b.no(word, "backup-fold")
    b.set("phones", SERIAL)
    b.set("emulator")
    b.no("emulator", "backup-fold")
    assert not any("force-stop" in line for line in b.log())


def second_start_refused(b):
    b.ok("backup-fold")
    (b.private / "session" / "lock").mkdir()
    before = b.log(), b.evidence(FOLD)
    for step in (["backup-fold"], ["fold-install"], ["backup-mac"]):
        code, out = b.run(*step)
        assert code != 0 and "another step" in out, out
    assert (b.log(), b.evidence(FOLD)) == before
    (b.private / "session" / "lock").rmdir()
    b.ok("fold-install")  # the copy from before still counts


def real_shaped_file_is_timed(b):
    b.ok("backup-fold")
    b.ok("fold-install")
    head = struct.pack("<8sBBHIhB", b"OpusHead", 1, 1, 0, 16000, 0, 0)
    first = shape.page(2, 0, shape.AUDIO, 0, bytes([len(head)]), head)
    rest = shape.page(2, 0, shape.DATA, 0, b"\1", b"x") + shape.page(0, HOURS_30 + 162, shape.AUDIO, 1, b"\1", b"x") + shape.page(4, HOURS_30 + 162, shape.DATA, 1, b"\1", b"x")
    real = b.private / "material" / "thirty-hours.ogg"
    real.parent.mkdir(parents=True)
    real.write_bytes(first + rest)
    b.ok("fold-perf-file")
    f = b.facts(FOLD, "Fold files")
    size = len(first + rest)
    assert f["load_real_shape_ms"] == f"{size} target=3000 met=yes bytes={size}", f
    # The device case asks for thirty hours to the sample. What is too much goes into the head's pre-skip; no other byte changes.
    timed = (b.state / "timed.ogg").read_bytes()
    assert timed[len(first):] == rest and struct.unpack("<H", timed[38:40]) == (162,), timed[:60]
    assert timed[:len(first)] == shape.page(2, 0, shape.AUDIO, 0, bytes([len(head)]), head[:10] + struct.pack("<H", 162) + head[12:])
    assert real.read_bytes() == first + rest
    assert (b.data / "cache" / "audio-30h.ogg").read_bytes() == (b.repo / "shared/build/perf/audio-30h.ogg").read_bytes(), "the suites would read the other file"
    b.set("suite_TranscriptPerfTest", "crash")
    b.no("load_real_shape_ms: failed", "fold-perf-file")
    b.unset("suite_TranscriptPerfTest")
    b.ok("fold-suites")
    real.write_bytes(first + rest[:-30])
    assert "MEASUREMENT UNAVAILABLE" in b.ok("fold-perf-file")


def dry_run_shows_every_step(b):
    out = b.ok("--print")
    steps = [line.split(":")[0] for line in out.splitlines() if re.match(r"[a-z-]+: \S", line)]
    assert steps == STEPS, steps
    assert b.log() == [] and not b.private.exists() and not b.evidence(MAC), "the dry run did something"
    told = {d: [line for line in out.splitlines() if line.startswith(f"OPERATOR {d}: ")] for d in ("Mac", "Fold")}
    assert all(0 < len(lines) <= 20 and max(map(len, lines)) <= 200 for lines in told.values()), {d: (len(x), max(map(len, x))) for d, x in told.items()}
    # Connected later, the library no longer counts as new (D-05), so no bill follows from it.
    [plaud] = [line for line in told["Mac"] if "Plaud" in line]
    assert "connect it first" in plaud and "US$" not in plaud, plaud
    # Which minute is which is said where it is noted, and where the two are typed.
    assert any("minute" in line and "language" in line for line in told["Mac"]), told["Mac"]
    # Only the phone can show that a part outlives the app's screen; the recording has to be longer than one part of 55 minutes.
    assert any("longer than an hour" in line and "Home" in line for line in told["Fold"]), told["Fold"]
    [score] = [line for line in out.splitlines() if line.startswith("score: ")]
    assert re.search("minute.*Mixed.*minute.*Hindi", score), score
    # Each step shows, at its start, what the operator has done by then.
    start = b.ok("backup-fold")
    lines = out.splitlines()
    at = lines.index(next(line for line in lines if line.startswith("backup-fold: ")))
    assert "\n".join(lines[at - 1:at + 1]) in start and lines[at - 1].startswith("OPERATOR Fold: "), start
    for args in ((), ("nonsense",), ("--print", "x"), ("backup-mac", "x")):
        code, out = b.run(*args) if args else (subprocess.run(["bash", str(b.repo / "tools/proof/session.sh")], env=b.env, capture_output=True).returncode, "usage")
        assert code == 2 and "usage" in out, (args, out)


def no_step_removes_data(b):
    there = b.phone_vault()
    (b.data / "files" / "vault").mkdir()
    (b.data / "files" / "vault" / "audio").write_text("sound")
    for s in ("backup-mac", "mac-build"):
        b.ok(s)
    scored(b)
    b.ok("score", "1", "2")
    with library(b.vault, version=2) as con:
        transcribed(con)
    b.ok("mac-facts")
    b.to_suites()
    b.ok("fold-suites")
    assert b.phone_vault() == there, "a step changed the phone's library"
    with library(b.data / "files", version=2) as con:
        transcribed(con)
    there = b.phone_vault()
    b.ok("fold-facts")
    assert b.facts(FOLD, "Fold facts")["safe_after"] == "4"
    assert b.phone_vault() == there and (b.data / "files" / "vault" / "audio").read_text() == "sound"
    log = "\n".join(b.log())
    for word in ("uninstall", "clear", "connectedDebugAndroidTest", "rm ", "mv ", "> files", "delete", "root", "reboot"):
        assert word not in log, word
    installs = [line for line in b.log() if " install " in line]
    assert len(installs) == 2 and all(" install -r -t " in line for line in installs), installs
    for f in (MAC, FOLD, D21):
        b.personal(b.evidence(f), f)
        r = subprocess.run(["bash", "tools/secret-shape-count.sh", f"{f.split('.')[0].replace('-', '')}=.planning/phases/03-transcription/evidence/raw/{f}"], cwd=b.repo, capture_output=True, text=True)
        assert r.returncode == 0, r.stdout + r.stderr  # the gate of 03-24 asks the same


CASES = (suites_green, suite_failure_fails, suite_crash_fails, zero_tests_fails, skipped_case_fails, missing_case_fails, backup_takes_all_three_files, backup_after_force_stop, torn_copy_fails,
         backup_wrong_version_fails, install_refused_without_backup, perf_file_missing_is_rebuilt_or_fails, old_perf_result_refused, score_uses_the_harness_python, no_step_removes_data, adb_comes_from_sdk_dir,
         quit_facts_need_an_open_run, facts_compare_each_recording, what_was_not_found_is_looked_at, mac_copy_is_the_library, one_phone_and_no_emulator, second_start_refused, real_shaped_file_is_timed, dry_run_shows_every_step)

if __name__ == "__main__":
    for test in CASES:
        with tempfile.TemporaryDirectory() as d:
            test(Bench(Path(d).resolve()))
        print(f"ok {test.__name__}", flush=True)
