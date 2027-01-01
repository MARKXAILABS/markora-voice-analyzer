"""Self-check for junit_cases.py (03-CONTRACTS.md #c-12-gates), on small result files it writes itself. It runs the tool as CI does.
Prints `ok <name>` per case and ends non-zero at the first failure."""
import subprocess
import sys
import tempfile
from pathlib import Path

TOOL = Path(__file__).resolve().parent / "junit_cases.py"
KEYS, TAPS = "a.b.KeysTest", "a.b.TapsTest"


def case(cls, name, inner=""):
    return f'<testcase name="{name}" classname="{cls}" time="0.1">{inner}</testcase>'


def results(folder, cls, *cases):
    folder.mkdir(exist_ok=True)
    (folder / f"TEST-{cls}.xml").write_text(f'<?xml version="1.0" encoding="UTF-8"?>\n<testsuite name="x">{"".join(cases)}</testsuite>\n')


def check(tmp, asked):
    """Exit code and output of the tool for the list `asked` and the results in `tmp/results`."""
    (tmp / "list.txt").write_text(asked)
    p = subprocess.run([sys.executable, "-I", str(TOOL), str(tmp / "results"), str(tmp / "list.txt")], capture_output=True, text=True)
    return p.returncode, p.stdout + p.stderr


def refuses(tmp, asked, *words):
    code, out = check(tmp, asked)
    assert code == 1, f"exit {code}: {out}"  # 1 is the tool's own no; a crash would be 1 too, so the words count
    assert "Traceback" not in out and all(w in out for w in words), out


def all_present_passes(tmp):
    # Gradle writes the target behind the name; both forms count, and so does a comment or an empty line in the list.
    results(tmp / "results", KEYS, case(KEYS, "types[jvm]"), case(KEYS, "moves"), case(KEYS, "notAsked", "<skipped/>"))
    results(tmp / "results", TAPS, case(TAPS, "types[jvm]"))
    code, out = check(tmp, f"# keys\n{KEYS} types\n\n{KEYS} moves\n{TAPS} types\n")
    assert code == 0, out
    assert [line for line in out.splitlines() if line.startswith("ran ")] == [f"ran {KEYS} types", f"ran {KEYS} moves", f"ran {TAPS} types"], out


def missing_file_fails(tmp):
    results(tmp / "results", KEYS, case(KEYS, "types[jvm]"))
    refuses(tmp, f"{KEYS} types\n{TAPS} types\n", f"{TAPS} types", "absent")
    (tmp / "results" / f"TEST-{KEYS}.xml").unlink()
    refuses(tmp, f"{KEYS} types\n", f"{KEYS} types", "absent")
    (tmp / "results").rmdir()
    refuses(tmp, f"{KEYS} types\n", f"{KEYS} types", "absent")


def missing_case_fails(tmp):
    results(tmp / "results", KEYS, case(KEYS, "typesMore[jvm]"), case(TAPS, "types[jvm]"))
    refuses(tmp, f"{KEYS} typesMore\n{KEYS} types\n", f"{KEYS} types", "absent")
    refuses(tmp, f"{KEYS}\n", "not a class and a case")


def skipped_case_fails(tmp):
    results(tmp / "results", KEYS, case(KEYS, "types[jvm]", "<skipped/>"), case(KEYS, "moves[jvm]"))
    refuses(tmp, f"{KEYS} moves\n{KEYS} types\n", f"{KEYS} types", "skipped")


def failed_case_fails(tmp):
    for word in ("failure", "error"):
        results(tmp / "results", KEYS, case(KEYS, "types[jvm]", f'<{word} message="no"/>'), case(KEYS, "moves[jvm]"))
        refuses(tmp, f"{KEYS} moves\n{KEYS} types\n", f"{KEYS} types", "failed")
    # Run twice, red once: red.
    results(tmp / "results", KEYS, case(KEYS, "types[jvm]", "<failure/>"), case(KEYS, "types[jvm]"))
    refuses(tmp, f"{KEYS} types\n", f"{KEYS} types", "failed")


def empty_list_fails(tmp):
    results(tmp / "results", KEYS, case(KEYS, "types[jvm]"))
    refuses(tmp, "", "names no case")
    refuses(tmp, "# types\n\n", "names no case")


if __name__ == "__main__":
    for test in (all_present_passes, missing_file_fails, missing_case_fails, skipped_case_fails, failed_case_fails, empty_list_fails):
        with tempfile.TemporaryDirectory() as d:
            test(Path(d).resolve())
        print(f"ok {test.__name__}", flush=True)
