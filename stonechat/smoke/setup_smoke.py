# Copyright (c) 2026 gureet
#
# SPDX-License-Identifier: AGPL-3.0-only
# Please see LICENSE files in the repository root for full details.

"""Prepares the users of the T1 emulator smoke test on the running rig (after `rig.sh up`).

- "smoker": logged in to the test bridge, then joined to the bridge's personal space and to all its
  chats. This stands in for a server with double puppeting, where the bridge joins the user itself.
  The emulator signs in as this user and should see the space filters.
- "invitee": logged in to the bridge too, but never joined to anything (the state without double
  puppeting). The emulator run may sign in as this user to check that no space filter appears.
  Only prepared with --with-invitee.

Writes KEY=VALUE lines to --out (git-ignored, under .rig/), for the workflow to append to GITHUB_ENV.
The password is the rig's per-run user password and is masked in Actions. Names of the rig's rooms are
test data and are printed. Run by the workflow, after `rig.sh up`:

    set -a; . stonechat/testrig/.rig/env; set +a
    python3 -I stonechat/smoke/setup_smoke.py --out stonechat/testrig/.rig/smoke.env
"""

import argparse
import os
import sys
import time
import urllib.parse

# `python3 -I` leaves this script's own folder out of the import path, and the rig scripts are elsewhere.
HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.join(HERE, "..", "testrig", "scripts"))

from rig_checks import RigFailure, full_sync, http, mask, prov, register, show  # noqa: E402
from rig_user import find_bridge, restart_bridge, sync_rooms  # noqa: E402

EXPECTED_PORTALS = 3
# M8a: a chat an ordinary rig user (not a bridge bot) invites the smoker to. The app never accepts it by itself, so it
# stays in Requests until 08_requests declines it.
REQUEST_CHAT = "Smoke request"


def regex_escape(text):
    """Maestro matches texts as regular expressions: escape what a room name may contain."""
    return "".join("\\" + c if c in ".^$*+?()[]{}|\\" else c for c in text)


def say(msg):
    print(msg, flush=True)


def bridge_login(bridge, user_id, token, remote_name):
    """Password-flow login to the test bridge. Each user needs its own remote name."""
    for api in ("v4", "v3"):
        status, step = prov(bridge, f"/{api}/login/start/password", user_id, token, "POST", {"client_capabilities": []})
        if status == 200:
            break
    else:
        raise RigFailure(f"login start failed: HTTP {status}: {show(step, 300)}")
    for _ in range(5):
        if step.get("type") == "complete":
            say(f"{user_id} logged in to the bridge over {api}")
            return api
        if step.get("type") != "user_input":
            raise RigFailure(f"unexpected login step type {step.get('type')}")
        fields = step.get("user_input", {}).get("fields", [])
        values = {f["id"]: ("rig-not-a-real-password" if f.get("type") == "password" else remote_name) for f in fields}
        path = f"/{api}/login/step/{step['login_id']}/{step['step_id']}/user_input?txn_id={urllib.parse.quote(step.get('txn_id', ''))}"
        status, step = prov(bridge, path, user_id, token, "POST", values)
        if status != 200 or not isinstance(step, dict):
            raise RigFailure(f"login step failed: HTTP {status}: {show(step, 300)}")
    raise RigFailure("login did not complete")


def wait_for_invites(hs, bridge, api, user_id, token):
    deadline = time.time() + 180
    space, invited, joined = None, set(), set()
    while time.time() < deadline:
        status, who = prov(bridge, f"/{api}/whoami", user_id, token)
        logins = who.get("logins", []) if isinstance(who, dict) else []
        space = logins[0].get("space_room") if logins else None
        joined, invited = sync_rooms(hs, token)
        if space and space in invited and len(invited - {space}) >= EXPECTED_PORTALS:
            return space, sorted(invited - {space})
        time.sleep(3)
    raise RigFailure(f"{user_id}: no pending invites in time: space {'present' if space else 'absent'}, "
                     f"{len(invited)} invites, {len(joined)} joined")


def join(hs, token, room_id):
    status, resp = http("POST", f"{hs}/_matrix/client/v3/join/{urllib.parse.quote(room_id)}", {}, token)
    if status != 200:
        raise RigFailure(f"join {room_id} failed: HTTP {status}: {show(resp, 200)}")


def room_name(hs, token, room_id):
    """The room's name as the user sees it, or '' when it has none."""
    status, resp = http("GET", f"{hs}/_matrix/client/v3/rooms/{urllib.parse.quote(room_id)}/state/m.room.name", token=token)
    return resp.get("name", "") if status == 200 and isinstance(resp, dict) else ""


def search_fragment(names):
    """M8b: the shortest part (3 characters or more, letters and digits only) of the first name that no other name holds,
    ignoring case, for 09_search to type. Maestro's inputText does not type spaces reliably (CI: "l f" arrived as
    " fl"), so a part never holds one. '' (the flow then skips the results) when the first chat has no such part."""
    if not names or not names[0]:
        return ""
    first, others = names[0], [n.casefold() for n in names[1:] if n]
    for length in range(3, len(first) + 1):
        for start in range(0, len(first) - length + 1):
            part = first[start:start + length]
            if not part.isalnum():
                continue
            if not any(part.casefold() in other for other in others):
                return part
    return ""


def make_request(hs, password, reg_token, invitee_id):
    """M8a: registers the user "asker", who makes a room and invites the smoker to it. Returns the room's name."""
    token, _ = register(hs, "asker", password, reg_token)
    body = {"name": REQUEST_CHAT, "preset": "private_chat", "invite": [invitee_id]}
    status, resp = http("POST", f"{hs}/_matrix/client/v3/createRoom", body, token)
    if status != 200 or not isinstance(resp, dict) or "room_id" not in resp:
        raise RigFailure(f"request room failed: HTTP {status}: {show(resp, 200)}")
    say("asker invited smoker to a room (a request from an ordinary user)")
    return REQUEST_CHAT


def set_favourite(hs, token, user_id, room_id):
    """M8a: tags a room m.favourite for the user, as the app's long-press sheet will (M8b)."""
    path = f"/_matrix/client/v3/user/{urllib.parse.quote(user_id)}/rooms/{urllib.parse.quote(room_id)}/tags/m.favourite"
    status, resp = http("PUT", f"{hs}{path}", {"order": 0.5}, token)
    if status != 200:
        raise RigFailure(f"favourite tag failed: HTTP {status}: {show(resp, 200)}")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--homeserver", default="http://localhost:8008")
    ap.add_argument("--out", required=True)
    ap.add_argument("--bridge-container", default="rig-bridge")
    ap.add_argument("--with-invitee", action="store_true")
    args = ap.parse_args()
    hs = args.homeserver.rstrip("/")
    reg_token = os.environ.get("RIG_REG_TOKEN", "")
    password = os.environ.get("RIG_USER_PASSWORD", "")
    if not reg_token or not password:
        raise RigFailure("RIG_REG_TOKEN and RIG_USER_PASSWORD must be set (source .rig/env)")
    mask(password)
    mask(reg_token)

    bridge = find_bridge(hs)
    users = [("smoker", "rig-smoker-login")]
    if args.with_invitee:
        users.append(("invitee", "rig-invitee-login"))
    tokens, ids = {}, {}
    api = "v4"
    for name, remote in users:
        tokens[name], ids[name] = register(hs, name, password, reg_token)
        api = bridge_login(bridge, ids[name], tokens[name], remote)
    # One restart connects every new login at once.
    restart_bridge(args.bridge_container, bridge)

    # M15: the web sign-in flows need the bridge's cookie flows, which only the bridge built from source has (the rig
    # patches them to open its own pages). The published image (2024) has none: the web flows are then skipped.
    status, who = prov(bridge, f"/{api}/whoami", ids["smoker"], tokens["smoker"])
    flow_ids = [f.get("id") for f in (who.get("login_flows") or [])] if isinstance(who, dict) else []
    web_flows = "cookies" in flow_ids and "localstorage" in flow_ids
    say(f"bridge login flows: {flow_ids}; web sign-in flows {'available' if web_flows else 'NOT available: 17 to 19 will be skipped'}")

    pending = {}
    for name, _ in users:
        pending[name] = wait_for_invites(hs, bridge, api, ids[name], tokens[name])
        say(f"{ids[name]} is invited to the space and {len(pending[name][1])} chats")

    # The smoker stands in for double puppeting: join the space first, then every chat.
    space, chats = pending["smoker"]
    join(hs, tokens["smoker"], space)
    for rid in chats:
        join(hs, tokens["smoker"], rid)
    time.sleep(3)
    joined, invited = sync_rooms(hs, tokens["smoker"])
    if not ({space, *chats} <= joined):
        raise RigFailure(f"smoker did not end up in the space and its chats: joined={len(joined)} invited={len(invited)}")
    space_name = room_name(hs, tokens["smoker"], space)
    chat_names = [room_name(hs, tokens["smoker"], rid) for rid in chats]
    say(f"smoker joined the space (name: {space_name!r}) and {len(chats)} chats (names: {chat_names!r})")
    # M8a: the first bridged chat is a favourite (the grid), and an ordinary user's invite waits in Requests.
    set_favourite(hs, tokens["smoker"], ids["smoker"], chats[0])
    say(f"smoker's favourite: {chat_names[0]!r}")
    request_name = make_request(hs, password, reg_token, ids["smoker"])
    invitee_chat_names = []
    if args.with_invitee:
        _, inv = sync_rooms(hs, tokens["invitee"])
        say(f"invitee is left with {len(inv)} pending invites and no joined bridge rooms")
        # M5: the invitee cannot read its chats' state yet, but the invite carries the room name (stripped state).
        invited_state = full_sync(hs, tokens["invitee"])["invited"]
        invitee_chat_names = [invited_state.get(rid, {}).get(("m.room.name", ""), {}).get("name", "") for rid in pending["invitee"][1]]
        say(f"invitee's chats, named in their invites: {invitee_chat_names!r}")

    os.makedirs(os.path.dirname(os.path.abspath(args.out)), exist_ok=True)
    lines = [
        "SMOKE_HOMESERVER_URL=http://10.0.2.2:8008",
        "SMOKE_USERNAME=smoker",
        f"SMOKE_PASSWORD={password}",
        f"SMOKE_SPACE_NAME={regex_escape(space_name)}",
    ]
    for i, n in enumerate(chat_names, 1):
        lines.append(f"SMOKE_CHAT{i}={regex_escape(n)}")
    lines.append(f"SMOKE_FAVOURITE_CHAT={regex_escape(chat_names[0])}")
    lines.append(f"SMOKE_REQUEST_CHAT={regex_escape(request_name)}")
    # M8b: typed into the search field as it is (not a pattern), so it is not escaped.
    fragment = search_fragment(chat_names)
    lines.append(f"SMOKE_SEARCH_FRAGMENT={fragment}")
    say(f"search fragment for the first chat: {fragment!r}")
    if args.with_invitee:
        lines.append("SMOKE_INVITEE_USERNAME=invitee")
        # An invited user cannot read the space's state, but the test bridge names every login's space from the
        # same password field value (T1 log), so the invitee's space has the smoker's space name.
        lines.append(f"SMOKE_INVITEE_SPACE_NAME={regex_escape(space_name)}")
        # M5: one of the invitee's chats by name (empty when no invite named it), for 05_invitee_auto_join.
        named = [n for n in invitee_chat_names if n]
        lines.append(f"SMOKE_INVITEE_CHAT1={regex_escape(named[0]) if named else ''}")
    lines.append(f"SMOKE_WEB_FLOWS={1 if web_flows else 0}")
    with open(args.out, "w") as fh:
        fh.write("\n".join(lines) + "\n")
    os.chmod(args.out, 0o600)
    say(f"smoke settings written to {args.out}")


if __name__ == "__main__":
    try:
        main()
    except RigFailure as err:
        print(f"setup_smoke failed: {err}", file=sys.stderr, flush=True)
        sys.exit(1)
