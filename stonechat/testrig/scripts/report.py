# Copyright (c) 2026 gureet
#
# SPDX-License-Identifier: AGPL-3.0-only
# Please see LICENSE files in the repository root for full details.

"""Render the rig's findings and memory table as markdown.
Usage: report.py <results dir> <homeserver config name>
Writes <results dir>/summary.md, prints it, and appends it to $GITHUB_STEP_SUMMARY when set."""

import json
import os
import sys

POINTS = [("startup", "After start-up, no user"), ("after_setup", "After login and bridged chats"),
          ("idle_1min", "One minute later, idle")]
NAMES = {"rig-tuwunel": "Homeserver (Tuwunel)", "rig-bridge": "Bridge (dummybridge)", "rig-proxy": "Proxy (nginx)"}


def read_tsv(path):
    if not os.path.exists(path):
        return []
    with open(path) as fh:
        return [line.rstrip("\n").split("\t") for line in fh if line.strip()]


def yn(value):
    return "yes" if value else "no"


def main():
    res, label = sys.argv[1], sys.argv[2]
    out = [f"## Test rig, homeserver configuration: {label}", ""]

    out += ["### Context", "", "| | |", "|---|---|"]
    for row in read_tsv(os.path.join(res, "context.tsv")):
        out.append(f"| {row[0]} | {row[1].replace('|', '/')} |")
    out.append("")

    fpath = os.path.join(res, "findings.json")
    if os.path.exists(fpath):
        with open(fpath) as fh:
            f = json.load(fh)
        a = f.get("answers", {})
        out += ["### Protocol checks", "", "| Step | Result |", "|---|---|"]
        for s in f.get("steps", []):
            out.append(f"| {s['name']} | {'ok' if s['ok'] else '**FAIL**'} {s['detail'][:160].replace('|', '/')} |")
        out += ["", "### Findings", "", "| Question | Answer |", "|---|---|"]
        rows = [
            ("`whoami` returns `logins[].space_room`", a.get("whoami_space_room")),
            ("`whoami` returns `bridge_bot`", a.get("whoami_bridge_bot")),
            ("`whoami` returns `management_room`", a.get("whoami_management_room")),
            ("`whoami` returns `network`", a.get("whoami_network")),
            ("`whoami` returns `login_flows`", a.get("whoami_login_flows")),
            ("The bridge's space has an `m.space.child` for every bridged room", a.get("space_contains_rooms")),
            ("Bridged rooms with an `m.space.parent` back to the space", a.get("portals_have_space_parent")),
            ("SDK model: number of space filters while the user is only invited", a.get("filters_when_only_invited")),
            ("SDK model: space filter appears once the user has joined the space", a.get("filters_show_space_after_joining_space")),
            ("SDK model: filter for the space lists all bridged rooms", a.get("space_filters_cover_all_rooms")),
        ]
        for q, v in rows:
            out.append(f"| {q} | {yn(v) if isinstance(v, bool) or v is None else v} |")
        st = f.get("stages", {})
        if st:
            out += ["", "Membership the user has without double puppeting: space "
                    f"**{st['invited_only']['space_membership']}**, bridged rooms "
                    f"{st['invited_only']['portal_memberships']}.", ""]
        out += ["", "<details><summary>findings.json</summary>", "", "```json",
                json.dumps(f, indent=2, sort_keys=True)[:12000], "```", "</details>", ""]
    else:
        out += ["No findings.json: the checks did not start.", ""]

    mem = read_tsv(os.path.join(res, "memory.tsv"))
    out += ["### Memory", "",
            "Each cell: `docker stats` / resident memory (VmRSS) of the container's main process. "
            "For a container with several processes trust the `docker stats` value.", "",
            "| Container | Homeserver config | " + " | ".join(p[1] for p in POINTS) + " |",
            "|---|---|" + "---|" * len(POINTS)]
    for name, pretty in NAMES.items():
        cells = []
        for key, _ in POINTS:
            hit = [r for r in mem if r[0] == key and r[1] == name]
            cells.append(f"{hit[0][2]} / {hit[0][3]}" if hit else "n/a")
        out.append(f"| {pretty} | {label} | " + " | ".join(cells) + " |")
    out += ["", "The test bridge is not WhatsApp, and a rig with a few rooms is not an account with thousands. "
            "These are the least this setup needs, not what a real account will need.", ""]

    text = "\n".join(out)
    with open(os.path.join(res, "summary.md"), "w") as fh:
        fh.write(text)
    print(text)
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a") as fh:
            fh.write(text + "\n")


if __name__ == "__main__":
    main()
