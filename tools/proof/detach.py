"""Starts a long proof run in its own session and returns at once (03-CONTRACTS.md #c-13-runner):

    python3 -I tools/proof/detach.py [--restart-once] <run> <mode> [args]

runs `tools/proof/run.sh <run> <mode> [args]`. Its log is `run.log` in the run's folder: the first line is
`PROOF restart_option: once|none`, the last one `PROOF finished: yes|no`; without that last line the run is still going.
With --restart-once a run that ends by SIGKILL is started once more, on the build that is installed already.
A name that is still running is refused. The log of an earlier run is kept as run-1.log, run-2.log, …
"""
from __future__ import annotations

import fcntl
import os
import re
import shutil
import signal
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent.parent
RUN_NAME = re.compile(r"[A-Za-z0-9][A-Za-z0-9_-]{0,39}")
SIGKILL_CODES = (-signal.SIGKILL, 128 + signal.SIGKILL)  # its own signal, or a shell between that reports it


class StillRunning(Exception):
    pass


def start(folder: Path, command: list[str], restart_once: bool) -> None:
    """Starts [command] under a supervisor of its own. Raises StillRunning while another one has [folder]."""
    folder.mkdir(parents=True, exist_ok=True)
    # The supervisor inherits this handle and with it the lock, so the lock lasts as long as the supervisor.
    lock = os.open(folder / "run.lock", os.O_RDWR | os.O_CREAT, 0o600)
    try:
        try:
            fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            raise StillRunning from None
        log = folder / "run.log"
        if log.exists():
            n = 1
            while (folder / f"run-{n}.log").exists():
                n += 1
            log.rename(folder / f"run-{n}.log")
        with open(log, "ab", buffering=0) as out:
            out.write(f"PROOF restart_option: {'once' if restart_once else 'none'}\n".encode())
            subprocess.Popen(
                [sys.executable, "-I", __file__, "--supervise", str(log), "once" if restart_once else "none", *command],
                stdin=subprocess.DEVNULL, stdout=out, stderr=out, start_new_session=True, pass_fds=[lock],
            )
    finally:
        os.close(lock)


def supervise(log: Path, restart_once: bool, command: list[str]) -> int:
    """Waits for [command] and writes the log's own lines. Its output is the log."""
    child = None

    def say(line: str) -> None:
        # The run may have ended in the middle of a line.
        with open(log, "rb") as f:
            f.seek(-1, os.SEEK_END)
            cut = f.read(1) != b"\n"
        os.write(1, (("\n" if cut else "") + line + "\n").encode())

    def stop(*_):
        raise SystemExit(143)

    signal.signal(signal.SIGTERM, stop)
    awake = shutil.which("caffeinate")  # macOS only; elsewhere the run goes on without it
    if awake:
        subprocess.Popen([awake, "-i", "-w", str(os.getpid())], stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    code = 1
    try:
        child = subprocess.Popen(command)
        code = child.wait()
        if restart_once and code in SIGKILL_CODES:
            say("PROOF restarted: 1")
            child = subprocess.Popen(command, env={**os.environ, "MARKORA_PROOF_INSTALLED": "1"})
            code = child.wait()
    except OSError as e:
        say(f"PROOF error: {type(e).__name__}")
    finally:
        if child is not None and child.poll() is None:  # the supervisor was told to stop
            child.terminate()
            child.wait()
            code = 1
        say(f"PROOF finished: {'yes' if code == 0 else 'no'}")
    return code


def app_name() -> str:
    """The one config value (C-02), read as the build reads it."""
    if "APP_NAME" in os.environ:
        return os.environ["APP_NAME"]
    for line in (ROOT / "gradle.properties").read_text().splitlines():
        if line.startswith("APP_NAME="):
            return line.split("=", 1)[1]
    raise SystemExit("MISSING: APP_NAME in gradle.properties")


def main(args: list[str]) -> int:
    if args[:1] == ["--supervise"]:
        return supervise(Path(args[1]), args[2] == "once", args[3:])
    restart_once = args[:1] == ["--restart-once"]
    args = args[1:] if restart_once else args
    # `material` holds the recordings of the proofs; `key` needs a person at the terminal.
    if len(args) < 2 or not RUN_NAME.fullmatch(args[0]) or args[0] == "material" or args[1] == "key":
        print("usage: detach.py [--restart-once] <run> <mode> [args]; <run> is a name of letters, digits, - and _", file=sys.stderr)
        return 2
    try:
        start(Path.home() / f"{app_name()}-private" / "phase3" / args[0], [str(ROOT / "tools" / "proof" / "run.sh"), *args], restart_once)
    except StillRunning:
        print(f"PROOF {args[0]}_started: no, it is still running")
        return 1
    print(f"PROOF {args[0]}_started: yes")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
