"""Self-check for detach.py (03-CONTRACTS.md #c-13-runner). Short shell children only: no Gradle, no network, no money.
Prints `ok <name>` per case and ends non-zero at the first failure."""
import importlib.util
import os
import subprocess
import sys
import tempfile
import time
from pathlib import Path

sys.dont_write_bytecode = True
TOOL = Path(__file__).resolve().parent / "detach.py"
_spec = importlib.util.spec_from_file_location("detach", TOOL)
detach = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(detach)

LIMIT_S = 20


def sh(script):
    return ["/bin/sh", "-c", script]


def log_of(folder):
    return folder / "run.log"


def finished(folder):
    """The lines of the run's log once its last line is there."""
    end = time.monotonic() + LIMIT_S
    while time.monotonic() < end:
        lines = log_of(folder).read_text().splitlines() if log_of(folder).exists() else []
        if lines and lines[-1].startswith("PROOF finished: "):
            return lines
        time.sleep(0.05)
    raise AssertionError(f"no last line after {LIMIT_S} s")


def run(folder, script, restart_once=False):
    detach.start(folder, sh(script), restart_once)
    return finished(folder)


def child_survives_parent(tmp):
    # The parent is a process of its own that ends at once; its whole process group is then told to go.
    parent = subprocess.Popen(
        [sys.executable, "-I", "-c",
         "import importlib.util, sys, pathlib\n"
         "sys.dont_write_bytecode = True\n"
         "s = importlib.util.spec_from_file_location('detach', sys.argv[1]); m = importlib.util.module_from_spec(s); s.loader.exec_module(m)\n"
         "m.start(pathlib.Path(sys.argv[2]), ['/bin/sh', '-c', 'sleep 1; echo alive'], False)\n"
         "print('started', flush=True); sys.stdin.read()",
         str(TOOL), str(tmp / "run")],
        stdin=subprocess.PIPE, stdout=subprocess.PIPE, start_new_session=True)
    assert parent.stdout.readline() == b"started\n"
    assert "alive" not in log_of(tmp / "run").read_text(), "start waited for the child"
    os.killpg(parent.pid, 1)
    parent.wait()
    assert finished(tmp / "run") == ["PROOF restart_option: none", "alive", "PROOF finished: yes"]


def says_its_restart_option(tmp):
    assert run(tmp / "a", "true", restart_once=True)[0] == "PROOF restart_option: once"
    assert run(tmp / "b", "true")[0] == "PROOF restart_option: none"


def last_line_says_finished(tmp):
    assert run(tmp / "a", "echo out; echo err >&2") == ["PROOF restart_option: none", "out", "err", "PROOF finished: yes"]
    assert run(tmp / "b", "exit 3")[-1] == "PROOF finished: no"
    assert run(tmp / "c", "printf cut")[-2:] == ["cut", "PROOF finished: yes"]
    detach.start(tmp / "d", [str(tmp / "no-such-command")], False)
    assert finished(tmp / "d")[-1] == "PROOF finished: no"


def second_start_refused(tmp):
    folder = tmp / "run"
    os.mkfifo(tmp / "go")
    detach.start(folder, sh(f"read x < {tmp}/go; echo first"), False)
    before = log_of(folder).read_text()
    try:
        detach.start(folder, sh("echo second"), False)
        raise AssertionError("a second start of a running name was allowed")
    except detach.StillRunning:
        pass
    assert log_of(folder).read_text() == before
    (tmp / "go").write_text("\n")
    assert finished(folder)[1:] == ["first", "PROOF finished: yes"]
    # Afterwards the name is free, and the log of the run before is kept.
    assert "again" in after_release(folder, "echo again")
    assert "first" in (folder / "run-1.log").read_text()


def after_release(folder, script):
    """The lock goes a moment after the last line is written."""
    end = time.monotonic() + LIMIT_S
    while True:
        try:
            return run(folder, script)
        except detach.StillRunning:
            assert time.monotonic() < end
            time.sleep(0.05)


def runs_without_caffeinate(tmp):
    path = os.environ["PATH"]
    try:
        os.environ["PATH"] = str(tmp)
        assert run(tmp / "without", "echo ran")[1:] == ["ran", "PROOF finished: yes"]
        # Control: where the command exists it holds the Mac awake for as long as the run is supervised.
        fake = tmp / "caffeinate"
        fake.write_text(f'#!/bin/sh\necho "$@" > {tmp}/asked\n')
        fake.chmod(0o755)
        run(tmp / "with", f"while [ ! -s {tmp}/asked ]; do /bin/sleep 0.05; done")
        option, wait, pid = (tmp / "asked").read_text().split()
        assert (option, wait) == ("-i", "-w") and int(pid) > 1
    finally:
        os.environ["PATH"] = path


# The first start notes its arguments and its environment, then dies; the second one ends well.
def dies_once(tmp, death):
    return f'echo "$0 installed=${{MARKORA_PROOF_INSTALLED:-no}}"; if [ ! -e {tmp}/died ]; then : > {tmp}/died; {death}; fi'


def restart_once_after_sigkill(tmp):
    for name, death in (("signal", "kill -9 $$"), ("shell", "exit 137")):
        folder = tmp / name
        folder.mkdir()
        lines = run(folder, dies_once(folder, death), restart_once=True)
        assert lines == [
            "PROOF restart_option: once", "/bin/sh installed=no", "PROOF restarted: 1", "/bin/sh installed=1", "PROOF finished: yes",
        ], lines


def second_sigkill_is_not_restarted(tmp):
    lines = run(tmp / "run", "echo start; kill -9 $$", restart_once=True)
    assert lines[1:] == ["start", "PROOF restarted: 1", "start", "PROOF finished: no"], lines


def normal_exit_is_not_restarted(tmp):
    for i, script in enumerate(("echo start", "echo start; exit 1", "echo start; kill -15 $$")):
        lines = run(tmp / str(i), script, restart_once=True)
        assert lines.count("start") == 1 and "PROOF restarted: 1" not in lines, lines


def no_restart_without_the_option(tmp):
    lines = run(tmp / "run", "echo start; kill -9 $$")
    assert lines == ["PROOF restart_option: none", "start", "PROOF finished: no"], lines


def bad_run_name_refused(tmp):
    for args in ([], ["name"], ["", "status"], ["a/b", "status"], ["..", "status"], ["material", "status"], ["--restart-once", "a b", "status"]):
        r = subprocess.run([sys.executable, "-I", str(TOOL), *args], capture_output=True, text=True, env={**os.environ, "HOME": str(tmp)})
        assert r.returncode == 2 and str(tmp) not in r.stdout + r.stderr, (args, r)
    assert list(tmp.iterdir()) == []


if __name__ == "__main__":
    os.environ.pop("MARKORA_PROOF_INSTALLED", None)
    for case in (
        child_survives_parent, says_its_restart_option, last_line_says_finished, second_start_refused, runs_without_caffeinate,
        restart_once_after_sigkill, second_sigkill_is_not_restarted, normal_exit_is_not_restarted, no_restart_without_the_option,
        bad_run_name_refused,
    ):
        with tempfile.TemporaryDirectory() as d:
            case(Path(d).resolve())
        print(f"ok {case.__name__}", flush=True)
