"""Shows that named test cases ran and passed (03-CONTRACTS.md #c-12-gates). A green test run does not say which cases were in it:

    python -I tools/proof/junit_cases.py <folder of JUnit files> <list>

The list holds one `<package.Class> <case>` a line; `#` begins a comment. Prints `ran <class> <case>` for each. Ends with 1 when a case
is absent, skipped or failed, and when the list names none.
"""
from __future__ import annotations

import sys
import xml.etree.ElementTree as ET
from pathlib import Path


def outcomes(folder: Path) -> dict[tuple[str, str], str]:
    """How each case ended. One that is there twice counts by its worse end."""
    rank = ["ran", "skipped", "failed"]
    out: dict[tuple[str, str], str] = {}
    for file in sorted(folder.glob("*.xml")):
        for case in ET.parse(file).iter("testcase"):
            inside = {child.tag for child in case}
            end = "failed" if inside & {"failure", "error"} else "skipped" if "skipped" in inside else "ran"
            key = (case.get("classname", ""), case.get("name", "").removesuffix("[jvm]"))
            out[key] = max(out.get(key, "ran"), end, key=rank.index)
    return out


def main(folder: str, asked: str) -> int:
    lines = [line for raw in Path(asked).read_text().splitlines() if (line := raw.split("#")[0].strip())]
    if not lines:
        print(f"FAIL: {asked} names no case")
        return 1
    found = outcomes(Path(folder))
    bad = 0
    for line in lines:
        words = line.split()
        end = found.get((words[0], words[1]), "absent") if len(words) == 2 else "not a class and a case"
        print(f"ran {line}" if end == "ran" else f"FAIL: {line}: {end}")
        bad += end != "ran"
    return 1 if bad else 0


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    sys.exit(main(sys.argv[1], sys.argv[2]))
