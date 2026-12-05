#!/usr/bin/env python3
"""Hermetic self-test of scripts/run-sdk-spike.sh (D-23, WR-02). Run: python3 -I scripts/test_run_sdk_spike.py

Fakes adb, `security` and scripts/gw, and wraps grep/awk/tr/wc so every external argv is logged. Checks
that no part of the key's secret tail reaches any argv or the terminal, and that logcat SPIKE lines are
withheld when logcat holds key text. The key is generated at run time; nothing real is ever read.
"""
import atexit
import os
import secrets
import shutil
import stat
import subprocess
import sys
import tempfile

SRC = os.path.join(os.path.dirname(os.path.abspath(__file__)), "run-sdk-spike.sh")
TMP = os.path.realpath(tempfile.mkdtemp())
atexit.register(shutil.rmtree, TMP, ignore_errors=True)
KEY = "sk-ant-api03-" + secrets.token_urlsafe(60)  # pragma: allowlist secret
SECRET_TAIL = KEY[13:]  # everything after the public stem


def script(path, body):
    with open(path, "w") as f:
        f.write("#!/usr/bin/env bash\n" + body)
    os.chmod(path, os.stat(path).st_mode | stat.S_IXUSR)


def setup(logcat):
    d = tempfile.mkdtemp(dir=TMP)
    os.makedirs(os.path.join(d, "repo", "scripts"))
    os.makedirs(os.path.join(d, "bin"))
    shutil.copy(SRC, os.path.join(d, "repo", "scripts", "run-sdk-spike.sh"))
    log = os.path.join(d, "argv.log")
    with open(os.path.join(d, "logcat.txt"), "w") as f:
        f.write(logcat)
    script(os.path.join(d, "repo", "scripts", "gw"), f'printf "gw %s\\n" "$*" >> "{log}"\n')
    script(os.path.join(d, "bin", "security"), f'printf "security %s\\n" "$*" >> "{log}"\nprintf "%s\\n" "$FAKE_KEY"\n')
    for tool in ("grep", "awk", "tr", "wc"):
        real = shutil.which(tool)
        script(os.path.join(d, "bin", tool), f'printf "{tool} %s\\n" "$*" >> "{log}"\nexec "{real}" "$@"\n')
    script(os.path.join(d, "bin", "adb"), f'''printf "adb %s\\n" "$*" >> "{log}"
case "$*" in
  devices) printf 'List of devices attached\\nemulator-5554\\tdevice\\n\\n' ;;
  "install -r "*) echo Success ;;
  "shell pm list instrumentation") printf 'instrumentation:com.markxailabs.markora.test/androidx.test.runner.AndroidJUnitRunner (target=com.markxailabs.markora)\\r\\n' ;;
  "shell -T "*) cat > "{d}/delivered" ;;
  "shell am instrument "*) printf 'INSTRUMENTATION_STATUS: class=x\\r\\nOK (3 tests)\\r\\n' ;;
  "logcat -b all -d") cat "{d}/logcat.txt" ;;
esac
''')
    return d


def run(logcat):
    d = setup(logcat)
    env = dict(os.environ, PATH=os.path.join(d, "bin") + os.pathsep + os.environ["PATH"], USER="t",
               MARKORA_ADB=os.path.join(d, "bin", "adb"), FAKE_KEY=KEY)
    p = subprocess.run(["bash", os.path.join(d, "repo", "scripts", "run-sdk-spike.sh")], env=env,
                       capture_output=True, text=True)
    out = p.stdout + p.stderr
    with open(os.path.join(d, "argv.log")) as f:
        argv = f.read()
    with open(os.path.join(d, "delivered")) as f:
        assert f.read() == KEY, "key not delivered over stdin"
    assert "grep -cF" in argv or "grep -cFf" in argv, argv  # the counter really ran through the wrapper
    for part in (SECRET_TAIL, KEY[-12:]):
        assert part not in argv, "key text in an external argv"
        assert part not in out, "key text printed"
    return p.returncode, out


def clean_run_prints_spike_lines_and_passes():
    rc, out = run("12-05 I markora : SPIKE stream ok\n12-05 I other : noise\n")
    assert rc == 0, out
    assert "markora : SPIKE stream ok" in out and "SPIKE-RESULT: PASS" in out and "KEY-PREFIX-IN-LOGCAT: 0" in out, out


def leaked_logcat_withholds_spike_lines():
    rc, out = run(f"12-05 I markora : SPIKE body {KEY}\n12-05 I markora : SPIKE stream ok\n")
    assert rc == 1, out
    assert "LOGCAT-SPIKE-LINES: withheld (logcat contains key text)" in out, out
    assert "SPIKE stream ok" not in out, out
    assert "SPIKE-RESULT: FAIL (key prefix found)" in out, out


def main():
    for t in (clean_run_prints_spike_lines_and_passes, leaked_logcat_withholds_spike_lines):
        try:
            t()
        except AssertionError as e:
            print(f"FAIL {t.__name__}: {e}")
            sys.exit(1)
        print(f"ok {t.__name__}")


if __name__ == "__main__":
    main()
