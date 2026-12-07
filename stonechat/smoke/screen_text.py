# Copyright (c) 2026 gureet
#
# SPDX-License-Identifier: AGPL-3.0-only
# Please see LICENSE files in the repository root for full details.

"""Prints the text on the screen from an Android `uiautomator dump` file, one line per element.

The builder of this workflow cannot see screenshots or download artifacts, so a failed run has to
show what was on screen as text in the job log. Usage: python3 -I screen_text.py ui.xml
"""

import sys
import xml.etree.ElementTree as ET


def main(path):
    try:
        root = ET.parse(path).getroot()
    except (OSError, ET.ParseError) as err:
        print(f"  (no screen dump: {err})")
        return
    count = 0
    for node in root.iter("node"):
        text = node.get("text", "")
        desc = node.get("content-desc", "")
        rid = node.get("resource-id", "")
        if not (text or desc or rid):
            continue
        count += 1
        parts = []
        if text:
            parts.append(f"text={text!r}")
        if desc:
            parts.append(f"desc={desc!r}")
        if rid:
            parts.append(f"id={rid.split('/')[-1]!r}")
        if node.get("clickable") == "true":
            parts.append("clickable")
        print("  " + " ".join(parts))
    if not count:
        print("  (the dump has no elements with text, description or id)")


if __name__ == "__main__":
    main(sys.argv[1])
