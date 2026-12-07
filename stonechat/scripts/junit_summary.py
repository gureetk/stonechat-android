# Copyright (c) 2026 gureet
#
# SPDX-License-Identifier: AGPL-3.0-only
# Please see LICENSE files in the repository root for full details.

"""Prints a markdown table of the JUnit results under a folder, for the Actions step summary.

Usage: junit_summary.py <folder> [--require-class NAME]
With --require-class, exits 1 unless that test class ran with at least one test, none skipped and none failed.
"""

import glob
import os
import sys
import xml.etree.ElementTree as ET


def main():
    args = sys.argv[1:]
    required = None
    if "--require-class" in args:
        i = args.index("--require-class")
        required = args[i + 1]
        del args[i:i + 2]
    root = args[0] if args else "."
    rows = []
    for path in sorted(glob.glob(os.path.join(root, "**", "test-results", "**", "TEST-*.xml"), recursive=True)):
        suite = ET.parse(path).getroot()
        rows.append((
            suite.get("name", "?"),
            int(suite.get("tests", 0)),
            int(suite.get("failures", 0)) + int(suite.get("errors", 0)),
            int(suite.get("skipped", 0)),
        ))
    print("| Test class | Tests | Failed | Skipped |")
    print("|---|---|---|---|")
    for name, tests, failed, skipped in rows:
        print(f"| `{name}` | {tests} | {failed} | {skipped} |")
    total = [sum(r[i] for r in rows) for i in (1, 2, 3)]
    print(f"| **Total** | {total[0]} | {total[1]} | {total[2]} |")
    if required:
        match = [r for r in rows if r[0] == required or r[0].endswith("." + required)]
        ok = bool(match) and all(r[1] > 0 and r[2] == 0 and r[3] == 0 for r in match)
        print()
        print(f"Required class `{required}`: {'ran, nothing skipped or failed' if ok else 'MISSING, SKIPPED OR FAILED'}")
        if not ok:
            print(f"{required} did not run completely", file=sys.stderr)
            sys.exit(1)


if __name__ == "__main__":
    main()
