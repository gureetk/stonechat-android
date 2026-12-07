# Copyright (c) 2026 gureet
#
# SPDX-License-Identifier: AGPL-3.0-only
# Please see LICENSE files in the repository root for full details.

"""Protocol checks for the Stonechat test rig. No Android app is involved.

Runs against the rig started by rig.sh: creates a test user, finds the bridge through
/.well-known/matrix/mautrix, reads GET /v4/whoami, logs in through the generic login-step API,
and then checks what a Matrix client would see of the bridge's personal space.

The "space filters" check is a port of how the Rust SDK builds Element X's space filters
(matrix-sdk-ui, crates/matrix-sdk-ui/src/spaces/mod.rs, build_space_state and build_space_filters).
It runs over the user's /sync response. It is a model of the SDK, not the SDK itself.

Nothing secret is printed: access tokens are masked and every value on the rig is a placeholder.
Exit status: 0 when every check ran to the end (a "no" answer is a finding, not a failure),
1 when the rig itself did not work (cannot register, whoami fails, login fails, ...).
"""

import argparse
import json
import os
import subprocess
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

SPACE_TYPE = "m.space"
API = "v4"  # provisioning API version in use; falls back to v3 for old bridges

findings = {"steps": [], "answers": {}}


# ----------------------------------------------------------------------------- helpers

def say(msg=""):
    print(msg, flush=True)


def head(title):
    say()
    say(f"--- {title}")


def record(name, ok, detail=""):
    findings["steps"].append({"name": name, "ok": ok, "detail": detail})
    say(f"[{'ok' if ok else 'FAIL'}] {name}" + (f": {detail}" if detail else ""))


class RigFailure(Exception):
    pass


def http(method, url, body=None, token=None, timeout=30):
    """Returns (status, parsed JSON or raw text). Never raises on an HTTP error status."""
    data = None
    headers = {"Accept": "application/json"}
    if body is not None:
        data = json.dumps(body).encode()
        headers["Content-Type"] = "application/json"
    if token:
        headers["Authorization"] = f"Bearer {token}"
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=timeout) as resp:
            raw = resp.read().decode("utf-8", "replace")
            status = resp.status
    except urllib.error.HTTPError as err:
        raw = err.read().decode("utf-8", "replace")
        status = err.code
    except (urllib.error.URLError, TimeoutError, OSError) as err:
        return 0, f"network error: {err}"
    try:
        return status, json.loads(raw)
    except ValueError:
        return status, raw


def show(obj, limit=2500):
    text = json.dumps(obj, indent=2, sort_keys=True) if not isinstance(obj, str) else obj
    return text if len(text) <= limit else text[:limit] + "\n... (cut)"


def mask(secret):
    if os.environ.get("GITHUB_ACTIONS") == "true":
        print(f"::add-mask::{secret}", flush=True)


# ----------------------------------------------------------------------------- user

def register(hs, username, password, reg_token):
    url = f"{hs}/_matrix/client/v3/register"
    body = {"username": username, "password": password, "initial_device_display_name": "rig-check"}
    status, resp = http("POST", url, body)
    for _ in range(5):
        if status == 200:
            mask(resp["access_token"])
            return resp["access_token"], resp["user_id"]
        if status != 401 or not isinstance(resp, dict) or "session" not in resp:
            raise RigFailure(f"register failed: HTTP {status}: {show(resp)}")
        done = resp.get("completed", [])
        flows = resp.get("flows", [])
        stages = [s for f in flows for s in f.get("stages", []) if s not in done]
        if "m.login.registration_token" in stages:
            auth = {"type": "m.login.registration_token", "token": reg_token}
        elif "m.login.dummy" in stages:
            auth = {"type": "m.login.dummy"}
        else:
            raise RigFailure(f"register: no stage I can complete. flows={show(flows)} completed={done}")
        auth["session"] = resp["session"]
        status, resp = http("POST", url, {**body, "auth": auth})
    raise RigFailure(f"register did not finish: HTTP {status}: {show(resp)}")


# ----------------------------------------------------------------------------- sync model

def parse_sync(sync):
    """Reduce a /sync response to {joined: {room: {state}}, invited: {room: {state}}}.
    state maps (event type, state key) to content."""
    out = {"joined": {}, "invited": {}}
    rooms = sync.get("rooms", {})
    for rid, room in rooms.get("join", {}).items():
        state = {}
        events = list(room.get("state", {}).get("events", []))
        events += [e for e in room.get("timeline", {}).get("events", []) if "state_key" in e]
        for ev in events:
            state[(ev["type"], ev["state_key"])] = ev.get("content", {})
        out["joined"][rid] = state
    for rid, room in rooms.get("invite", {}).items():
        state = {}
        for ev in room.get("invite_state", {}).get("events", []):
            state[(ev["type"], ev.get("state_key", ""))] = ev.get("content", {})
        out["invited"][rid] = state
    return out


def full_sync(hs, token):
    status, resp = http("GET", f"{hs}/_matrix/client/v3/sync?full_state=true&timeout=0", token=token, timeout=60)
    if status != 200:
        raise RigFailure(f"sync failed: HTTP {status}: {show(resp)}")
    return parse_sync(resp)


def room_type(state):
    return state.get(("m.room.create", ""), {}).get("type")


def sdk_space_filters(model):
    """Port of the Rust SDK's space filter derivation (see module docstring).
    Only JOINED spaces count. Edges come from m.space.child and m.space.parent state in joined
    spaces. Level 0 = a top-level joined space with its direct children. Level 1 = each joined
    space among those children, with all its descendants."""
    joined = model["joined"]
    spaces = {rid for rid, st in joined.items() if room_type(st) == SPACE_TYPE}
    children = {s: [] for s in spaces}

    def add_edge(parent, child):
        if child not in children[parent]:
            children[parent].append(child)

    for space in spaces:
        for (etype, key), content in joined[space].items():
            if etype == "m.space.parent" and isinstance(content.get("via"), list) and key in spaces:
                add_edge(key, space)
            if etype == "m.space.child" and isinstance(content.get("via"), list):
                add_edge(space, key)
    has_parent = {c for kids in children.values() for c in kids}
    top = sorted(s for s in spaces if s not in has_parent)

    def subtree(root, seen=None):
        seen = seen if seen is not None else set()
        for kid in children.get(root, []):
            if kid not in seen:
                seen.add(kid)
                subtree(kid, seen)
        return seen

    filters = []
    for space in top:
        filters.append({"space": space, "level": 0, "descendants": sorted(children[space])})
        for kid in children[space]:
            if kid in spaces:
                filters.append({"space": kid, "level": 1, "descendants": sorted(subtree(kid))})
    return filters


# ----------------------------------------------------------------------------- bridge API

def prov(bridge, path, user_id, token, method="GET", body=None):
    url = f"{bridge}/_matrix/provision{path}"
    sep = "&" if "?" in path else "?"
    url += f"{sep}user_id={urllib.parse.quote(user_id)}"
    return http(method, url, body, token)


def whoami_flags(who):
    flags = {}
    for key in ("network", "login_flows", "bridge_bot", "management_room", "homeserver", "command_prefix"):
        value = who.get(key)
        flags[key] = value not in (None, "", [], {})
    logins = who.get("logins") or []
    flags["logins_count"] = len(logins)
    flags["logins[].space_room"] = bool(logins) and all(bool(login.get("space_room")) for login in logins)
    net = who.get("network") or {}
    flags["network.fields"] = sorted(k for k, v in net.items() if v not in (None, ""))
    return flags


# ----------------------------------------------------------------------------- main

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--homeserver", required=True)
    ap.add_argument("--server-name", required=True)
    ap.add_argument("--results", required=True)
    ap.add_argument("--label", required=True, help="homeserver configuration name, for the report")
    ap.add_argument("--bridge-config", help="bridge config.yaml, read for personal_filtering_spaces")
    ap.add_argument("--bridge-container", default="rig-bridge")
    args = ap.parse_args()
    hs = args.homeserver.rstrip("/")
    os.makedirs(args.results, exist_ok=True)
    findings["label"] = args.label
    code = 0
    try:
        run(args, hs)
    except RigFailure as err:
        record("rig", False, str(err))
        code = 1
    finally:
        path = os.path.join(args.results, "findings.json")
        with open(path, "w") as fh:
            json.dump(findings, fh, indent=2, sort_keys=True)
        say(f"\nfindings written to {path}")
    sys.exit(code)


def run(args, hs):
    reg_token = os.environ.get("RIG_REG_TOKEN", "")
    password = os.environ.get("RIG_USER_PASSWORD", "")
    if not reg_token or not password:
        raise RigFailure("RIG_REG_TOKEN and RIG_USER_PASSWORD must be set (rig.sh does this)")
    mask(password)

    head("Homeserver")
    status, versions = http("GET", f"{hs}/_matrix/client/versions")
    record("client versions", status == 200, f"HTTP {status}, latest {sorted(versions.get('versions', []))[-1:] if isinstance(versions, dict) else '?'}")
    if isinstance(versions, dict):
        feats = versions.get("unstable_features", {})
        findings["homeserver_features"] = sorted(k for k, v in feats.items() if v)
        say("unstable features: " + ", ".join(findings["homeserver_features"][:40]))

    head("Discovery: /.well-known/matrix/mautrix")
    status, wk = http("GET", f"{hs}/.well-known/matrix/mautrix")
    bridges = wk.get("fi.mau.bridges", []) if isinstance(wk, dict) else []
    record("well-known lists the bridge", status == 200 and bool(bridges), f"HTTP {status}: {json.dumps(wk)}")
    if not bridges:
        raise RigFailure("no bridge in the well-known file")
    bridge = bridges[0].rstrip("/")
    status, _ = http("GET", f"{bridge}/_matrix/mau/live")
    record("bridge liveness", status == 200, f"{bridge}/_matrix/mau/live -> HTTP {status}")

    head("Test user")
    token, user_id = register(hs, "testuser", password, reg_token)
    record("user registered", True, user_id)

    head("GET /v4/whoami before login")
    global API
    for API in ("v4", "v3"):
        status, who = prov(bridge, f"/{API}/whoami", user_id, token)
        record(f"whoami {API} (before login)", status == 200 and isinstance(who, dict), f"HTTP {status}")
        if status == 200:
            break
    findings["api_version"] = API if status == 200 else None
    if status != 200:
        raise RigFailure(f"whoami failed: {show(who)}")
    if API != "v4":
        say("NOTE: this bridge has no /v4 endpoints, so the older /v3 ones are used from here on.")
    say(show(who))
    findings["whoami_before"] = whoami_flags(who)
    say("flags: " + json.dumps(findings["whoami_before"], sort_keys=True))

    head("Login flows and one complete login")
    status, flows = prov(bridge, f"/{API}/login/flows", user_id, token)
    flow_ids = [f.get("id") for f in flows.get("flows", [])] if isinstance(flows, dict) else []
    record("login flows listed", status == 200 and bool(flow_ids), f"HTTP {status}: {flow_ids}")
    findings["login_flows"] = flow_ids
    if "password" not in flow_ids:
        raise RigFailure("test bridge has no 'password' login flow")
    status, step = prov(bridge, f"/{API}/login/start/password", user_id, token, "POST", {})
    if status != 200 or not isinstance(step, dict):
        raise RigFailure(f"login start failed: HTTP {status}: {show(step)}")
    steps_seen = [f"{step.get('type')}:{step.get('step_id')}"]
    login_id = step["login_id"]
    say(f"first step: {steps_seen[0]}, fields: {[f.get('id') for f in step.get('user_input', {}).get('fields', [])]}")
    for _ in range(4):
        if step.get("type") == "complete":
            break
        if step.get("type") != "user_input":
            raise RigFailure(f"unexpected login step: {show(step)}")
        inputs = {"username": "rig-login", "password": "rig-not-a-real-password"}
        path = f"/{API}/login/step/{login_id}/{step['step_id']}/user_input?txn_id={step.get('txn_id', '')}"
        status, step = prov(bridge, path, user_id, token, "POST", inputs)
        if status != 200 or not isinstance(step, dict):
            raise RigFailure(f"login step failed: HTTP {status}: {show(step)}")
        steps_seen.append(f"{step.get('type')}:{step.get('step_id')}")
    record("login completed through the generic step API", step.get("type") == "complete", " -> ".join(steps_seen))
    findings["login_steps"] = steps_seen
    if step.get("type") != "complete":
        raise RigFailure("login did not reach 'complete'")

    head("GET /v4/whoami after login")
    status, who = prov(bridge, f"/{API}/whoami", user_id, token)
    say(show(who))
    findings["whoami_after_login"] = whoami_flags(who)
    say("flags: " + json.dumps(findings["whoami_after_login"], sort_keys=True))

    head("Bridged chats")
    # The test bridge only creates its portals when a login connects, and a new login is not
    # connected until the bridge starts (checked in mautrix-go: bridgev2 calls Connect only when
    # the bridge starts or reconnects). So restart the bridge once, as a real deployment would.
    say(f"restarting {args.bridge_container} so that the new login connects and creates its portals")
    subprocess.run(["docker", "restart", args.bridge_container], check=False, capture_output=True)
    deadline = time.time() + 90
    while time.time() < deadline:
        status, _ = http("GET", f"{bridge}/_matrix/mau/live")
        if status == 200:
            break
        time.sleep(2)
    # Give the bridge time to create 3 portals and the personal space.
    expected_portals = 3
    model, space_id, who = None, None, {}
    deadline = time.time() + 120
    while time.time() < deadline:
        status, who = prov(bridge, f"/{API}/whoami", user_id, token)
        logins = who.get("logins", []) if isinstance(who, dict) else []
        space_id = logins[0].get("space_room") if logins else None
        model = full_sync(hs, token)
        seen = set(model["invited"]) | set(model["joined"])
        mgmt_now = who.get("management_room") if isinstance(who, dict) else None
        others = seen - {r for r in (space_id, mgmt_now) if r}
        if space_id and space_id in seen and len(others) >= expected_portals:
            break
        time.sleep(3)
    findings["whoami_final"] = whoami_flags(who)
    say(show(who))
    mgmt = who.get("management_room") if isinstance(who, dict) else None
    seen = set(model["invited"]) | set(model["joined"])
    portals = sorted(seen - {r for r in (space_id, mgmt) if r})
    record("bridge created a personal space", bool(space_id) and space_id in seen,
           f"space_room from whoami: {space_id}; user's view: "
           f"{'joined' if space_id in model['joined'] else 'invited' if space_id in model['invited'] else 'absent'}")
    record("bridged chats exist", len(portals) >= expected_portals, f"{len(portals)} portal rooms (expected {expected_portals})")
    findings["portal_count"] = len(portals)
    findings["management_room"] = mgmt or None
    if mgmt:
        findings["management_room_membership"] = "joined" if mgmt in model["joined"] else "invited" if mgmt in model["invited"] else "absent"
    if not space_id or space_id not in seen:
        # Still useful: say what the user does see.
        say("Rooms the user sees: " + json.dumps({"joined": sorted(model["joined"]), "invited": sorted(model["invited"])}))
        findings["answers"]["whoami_space_room"] = bool(space_id)
        findings["answers"]["space_contains_rooms"] = False
        findings["answers"]["space_filters_show_space"] = False
        raise RigFailure("no personal space for the user; cannot check space contents")

    # Stage 1: the user has only been invited (no double puppeting on the rig).
    stages = {}
    inv_state = model["invited"].get(space_id) or model["joined"].get(space_id, {})
    stages["invited_only"] = {
        "space_membership": "joined" if space_id in model["joined"] else "invited",
        "portal_memberships": {"joined": sum(r in model["joined"] for r in portals),
                               "invited": sum(r in model["invited"] for r in portals)},
        "invite_state_event_types": sorted({t for (t, _k) in inv_state}),
        "space_type_visible_in_invite": room_type(inv_state) if inv_state else None,
        "filters": sdk_space_filters(model),
    }

    # Stage 2: the user accepts the invite to the space only.
    def join(rid):
        status, resp = http("POST", f"{hs}/_matrix/client/v3/join/{urllib.parse.quote(rid)}", {}, token)
        return status == 200, f"HTTP {status}" if status != 200 else ""

    if space_id in model["invited"]:
        ok, detail = join(space_id)
        record("user joins the personal space", ok, detail)
        time.sleep(3)
    model2 = full_sync(hs, token)
    space_state = model2["joined"].get(space_id, {})
    child_events = {k: c for (t, k), c in space_state.items() if t == "m.space.child"}
    stages["space_joined"] = {
        "space_type": room_type(space_state),
        "m.space.child_events": {rid: (c.get("via") is not None) for rid, c in child_events.items()},
        "filters": sdk_space_filters(model2),
    }

    # Stage 3: the user accepts every invite (all bridged chats).
    for rid in portals:
        if rid in model2["invited"]:
            ok, detail = join(rid)
            if not ok:
                record(f"user joins portal {rid}", False, detail)
    time.sleep(3)
    model3 = full_sync(hs, token)
    stages["all_joined"] = {
        "portal_memberships": {"joined": sum(r in model3["joined"] for r in portals),
                               "invited": sum(r in model3["invited"] for r in portals)},
        "filters": sdk_space_filters(model3),
        "portal_state_event_types": sorted({t for r in portals for (t, _k) in model3["joined"].get(r, {})}),
        "portals_with_space_parent": sum(
            any(t == "m.space.parent" and k == space_id for (t, k) in model3["joined"].get(r, {})) for r in portals),
        "portals_with_bridge_info": sum(
            any(t in ("m.bridge", "uk.half-shot.bridge") for (t, _k) in model3["joined"].get(r, {})) for r in portals),
    }
    findings["stages"] = stages

    # Sample of what a client can read about the network of a bridged room.
    for rid in portals:
        for (t, k), content in model3["joined"].get(rid, {}).items():
            if t in ("m.bridge", "uk.half-shot.bridge"):
                findings["bridge_info_sample"] = {"type": t, "content": content}
                break
        if "bridge_info_sample" in findings:
            break

    head("Answers")
    wf = findings["whoami_final"]
    own = lambda f: f.get("descendants", [])  # noqa: E731
    shown = [f for f in stages["all_joined"]["filters"] if f["space"] == space_id and f["level"] == 0]
    covers = bool(shown) and set(portals) <= set(own(shown[0]))
    child_ids = set(stages["space_joined"]["m.space.child_events"])
    answers = {
        "whoami_space_room": bool(wf.get("logins[].space_room")),
        "whoami_bridge_bot": bool(wf.get("bridge_bot")),
        "whoami_management_room": bool(wf.get("management_room")),
        "whoami_network": bool(wf.get("network")),
        "whoami_login_flows": bool(wf.get("login_flows")),
        "space_contains_rooms": set(portals) <= child_ids,
        "space_child_count": len(child_ids),
        "portals_have_space_parent": stages["all_joined"]["portals_with_space_parent"],
        "filters_when_only_invited": len(stages["invited_only"]["filters"]),
        "filters_show_space_after_joining_space": any(f["space"] == space_id for f in stages["space_joined"]["filters"]),
        "space_filters_show_space": bool(shown),
        "space_filters_cover_all_rooms": covers,
    }
    findings["answers"].update(answers)
    say(show(answers))
    say()
    say("stages: " + show(stages, 6000))


if __name__ == "__main__":
    main()
