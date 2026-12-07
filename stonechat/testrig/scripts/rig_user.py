# Copyright (c) 2026 gureet
#
# SPDX-License-Identifier: AGPL-3.0-only
# Please see LICENSE files in the repository root for full details.

"""Prepares users on the running rig for the Gradle rig test of M3 (BridgeRigTest).

- "bridged": logged in to the test bridge through the password flow. The bridge is restarted so the
  login connects. The script then waits until the user is invited to the bridge's personal space and
  its three chats, and joins none of them (the state without double puppeting).
- "outsider": creates an ordinary room and invites "bridged" to it. The app must leave this invite alone.
- "fresh": registered only. The Gradle test logs it in and out through the typed client.

Writes the users' IDs and tokens to .rig/user.env (git-ignored). Never prints a token; in Actions every
token is masked. Run by the workflow stonechat-networks-rig.yml, after `rig.sh up`.
"""

import argparse
import os
import subprocess
import sys
import time
import urllib.parse

# rig.sh runs scripts with `python3 -I`, which leaves this folder out of the import path.
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from rig_checks import RigFailure, http, mask, prov, register, show  # noqa: E402

EXPECTED_PORTALS = 3


def say(msg):
    print(msg, flush=True)


def sync_rooms(hs, token):
    status, resp = http("GET", f"{hs}/_matrix/client/v3/sync?timeout=0", token=token, timeout=60)
    if status != 200 or not isinstance(resp, dict):
        raise RigFailure(f"sync failed: HTTP {status}: {show(resp, 300)}")
    rooms = resp.get("rooms", {})
    return set(rooms.get("join", {})), set(rooms.get("invite", {}))


def find_bridge(hs):
    status, wk = http("GET", f"{hs}/.well-known/matrix/mautrix")
    bridges = wk.get("fi.mau.bridges", []) if isinstance(wk, dict) else []
    if status != 200 or not bridges:
        raise RigFailure(f"no bridge in the well-known file: HTTP {status}")
    return bridges[0].rstrip("/")


def bridge_login(bridge, user_id, token):
    """Logs the user in through the password flow, with whatever API version the bridge has."""
    for api in ("v4", "v3"):
        status, step = prov(bridge, f"/{api}/login/start/password", user_id, token, "POST", {"client_capabilities": []})
        if status == 200:
            break
    else:
        raise RigFailure(f"login start failed: HTTP {status}: {show(step, 300)}")
    for _ in range(5):
        if step.get("type") == "complete":
            say(f"bridged user logged in to the bridge over {api}")
            return api
        if step.get("type") != "user_input":
            raise RigFailure(f"unexpected login step type {step.get('type')}")
        fields = step.get("user_input", {}).get("fields", [])
        values = {f["id"]: ("rig-not-a-real-password" if f.get("type") == "password" else "rig-bridged-login") for f in fields}
        path = f"/{api}/login/step/{step['login_id']}/{step['step_id']}/user_input?txn_id={urllib.parse.quote(step.get('txn_id', ''))}"
        status, step = prov(bridge, path, user_id, token, "POST", values)
        if status != 200 or not isinstance(step, dict):
            raise RigFailure(f"login step failed: HTTP {status}: {show(step, 300)}")
    raise RigFailure("login did not complete")


def restart_bridge(container, bridge):
    say(f"restarting {container} so the new login connects and creates its chats")
    subprocess.run(["docker", "restart", container], check=False, capture_output=True)
    deadline = time.time() + 90
    while time.time() < deadline:
        status, _ = http("GET", f"{bridge}/_matrix/mau/live")
        if status == 200:
            return
        time.sleep(2)
    raise RigFailure("bridge did not come back after the restart")


def wait_for_invites(hs, bridge, api, user_id, token):
    deadline = time.time() + 150
    space, invited, joined = None, set(), set()
    while time.time() < deadline:
        status, who = prov(bridge, f"/{api}/whoami", user_id, token)
        logins = who.get("logins", []) if isinstance(who, dict) else []
        space = logins[0].get("space_room") if logins else None
        joined, invited = sync_rooms(hs, token)
        if space and space in invited and len(invited - {space}) >= EXPECTED_PORTALS:
            say(f"bridged user is invited to the space and {len(invited - {space})} other rooms, joined to {len(joined)}")
            return space
        time.sleep(3)
    raise RigFailure(f"no pending invites in time: space {'present' if space else 'absent'}, "
                     f"{len(invited)} invites, {len(joined)} joined")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--homeserver", default="http://localhost:8008")
    ap.add_argument("--out", required=True, help="file to write the users to (under .rig/)")
    ap.add_argument("--bridge-container", default="rig-bridge")
    args = ap.parse_args()
    hs = args.homeserver.rstrip("/")
    reg_token = os.environ.get("RIG_REG_TOKEN", "")
    password = os.environ.get("RIG_USER_PASSWORD", "")
    if not reg_token or not password:
        raise RigFailure("RIG_REG_TOKEN and RIG_USER_PASSWORD must be set (source .rig/env)")
    mask(password)
    mask(reg_token)

    bridge = find_bridge(hs)
    bridged_token, bridged_id = register(hs, "bridged", password, reg_token)
    outsider_token, outsider_id = register(hs, "outsider", password, reg_token)
    fresh_token, fresh_id = register(hs, "fresh", password, reg_token)
    say(f"registered {bridged_id}, {outsider_id}, {fresh_id}")

    api = bridge_login(bridge, bridged_id, bridged_token)
    restart_bridge(args.bridge_container, bridge)
    space = wait_for_invites(hs, bridge, api, bridged_id, bridged_token)

    status, resp = http("POST", f"{hs}/_matrix/client/v3/createRoom",
                        {"preset": "private_chat", "name": "Outsider room", "invite": [bridged_id]}, outsider_token)
    if status != 200 or "room_id" not in resp:
        raise RigFailure(f"outsider could not create a room: HTTP {status}: {show(resp, 300)}")
    outsider_room = resp["room_id"]
    deadline = time.time() + 30
    while outsider_room not in sync_rooms(hs, bridged_token)[1]:
        if time.time() > deadline:
            raise RigFailure("the outsider's invite did not arrive")
        time.sleep(2)
    say(f"outsider room {outsider_room} invites the bridged user; bridge space is {space}")

    os.makedirs(os.path.dirname(os.path.abspath(args.out)), exist_ok=True)
    with open(args.out, "w") as fh:
        fh.write(f"RIG_HOMESERVER={hs}\n")
        fh.write(f"RIG_USER_ID={bridged_id}\n")
        fh.write(f"RIG_USER_TOKEN={bridged_token}\n")
        fh.write(f"RIG_FRESH_USER_ID={fresh_id}\n")
        fh.write(f"RIG_FRESH_USER_TOKEN={fresh_token}\n")
        fh.write(f"RIG_OUTSIDER_ROOM_ID={outsider_room}\n")
    os.chmod(args.out, 0o600)
    say(f"users written to {args.out}")


if __name__ == "__main__":
    try:
        main()
    except RigFailure as err:
        print(f"rig_user failed: {err}", file=sys.stderr, flush=True)
        sys.exit(1)
