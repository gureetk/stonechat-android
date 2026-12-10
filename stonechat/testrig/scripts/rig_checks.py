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


def check_sign_in_pages():
    """M15: the pages the patched test bridge's cookie flows open, served by the rig's proxy on port 29330."""
    head("Sign-in pages of the cookie flows (M15)")
    for page, marker in (("cookies.html", "document.cookie"), ("localstorage.html", "localStorage.setItem")):
        status, body = http("GET", f"http://localhost:29330/pages/{page}")
        text = body if isinstance(body, str) else ""
        record(f"rig page {page} answers", status == 200 and "Rig page" in text and marker in text, f"HTTP {status}, {len(text)} bytes")
    status, _ = http("GET", "http://localhost:29330/")
    record("only /pages/ is served on 29330", status == 404, f"HTTP {status} for /")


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

    check_sign_in_pages()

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
    last_count, stable = -1, 0
    while time.time() < deadline:
        status, who = prov(bridge, f"/{API}/whoami", user_id, token)
        logins = who.get("logins", []) if isinstance(who, dict) else []
        space_id = logins[0].get("space_room") if logins else None
        model = full_sync(hs, token)
        seen = set(model["invited"]) | set(model["joined"])
        count = len(seen - ({space_id} if space_id else set()))
        # Done when the space is there, at least the expected rooms exist, and the number stopped changing.
        stable = stable + 1 if count == last_count else 0
        last_count = count
        if space_id and space_id in seen and count >= expected_portals and stable >= 2:
            break
        time.sleep(3)
    seen = set(model["invited"]) | set(model["joined"])
    others = sorted(seen - {space_id})
    record("bridge created a personal space", bool(space_id) and space_id in seen,
           f"space_room from whoami: {space_id}; user's view: "
           f"{'joined' if space_id in model['joined'] else 'invited' if space_id in model['invited'] else 'absent'}")
    if not space_id or space_id not in seen:
        say("Rooms the user sees: " + json.dumps({"joined": sorted(model["joined"]), "invited": sorted(model["invited"])}))
        findings["whoami_final"] = whoami_flags(who)
        findings["answers"].update({"whoami_space_room": bool(space_id), "space_contains_rooms": False,
                                    "space_filters_show_space": False})
        raise RigFailure("no personal space for the user; cannot check space contents")

    def join(rid):
        status, resp = http("POST", f"{hs}/_matrix/client/v3/join/{urllib.parse.quote(rid)}", {}, token)
        return status == 200, (f"HTTP {status}: {show(resp, 200)}" if status != 200 else "")

    def memberships(m, rooms):
        return {"joined": sum(r in m["joined"] for r in rooms), "invited": sum(r in m["invited"] for r in rooms)}

    stages = {}
    # Stage 1: the user has only been invited (no double puppeting on the rig).
    inv_state = model["invited"].get(space_id) or model["joined"].get(space_id, {})
    stages["1_invited_only"] = {
        "space_membership": "joined" if space_id in model["joined"] else "invited",
        "other_rooms_memberships": memberships(model, others),
        "invite_state_event_types": sorted({t for (t, _k) in inv_state}),
        "space_type_visible_in_invite": room_type(inv_state) if inv_state else None,
        "sdk_model_filters": sdk_space_filters(model),
    }

    # Stage 2: the user accepts the invite to the space only.
    if space_id in model["invited"]:
        ok, detail = join(space_id)
        record("user joins the personal space", ok, detail)
        time.sleep(3)
    model2 = full_sync(hs, token)
    space_state = model2["joined"].get(space_id, {})
    child_ids = sorted(k for (t, k), c in space_state.items() if t == "m.space.child" and isinstance(c.get("via"), list))
    stages["2_space_joined"] = {
        "space_type": room_type(space_state),
        "space_has_bridge_info": any(t in ("m.bridge", "uk.half-shot.bridge") for (t, _k) in space_state),
        "m.space.child_count": len(child_ids),
        "sdk_model_filters": sdk_space_filters(model2),
    }

    # Stage 3: the user accepts every other invite.
    for rid in others:
        if rid in model2["invited"]:
            ok, detail = join(rid)
            if not ok:
                record(f"user joins {rid}", False, detail)
    time.sleep(3)
    model3 = full_sync(hs, token)

    def bridge_info(state):
        for (t, _k), content in state.items():
            if t in ("m.bridge", "uk.half-shot.bridge"):
                return t, content
        return None, None

    portals, other_rooms = [], []
    for rid in others:
        st = model3["joined"].get(rid, {})
        t, content = bridge_info(st)
        (portals if t else other_rooms).append(rid)
        if t and "bridge_info_sample" not in findings:
            findings["bridge_info_sample"] = {"type": t, "content": content}
    status, who = prov(bridge, f"/{API}/whoami", user_id, token)
    findings["whoami_final"] = whoami_flags(who)
    mgmt = who.get("management_room") if isinstance(who, dict) else None
    findings["management_room"] = mgmt or None
    def describe(rid):
        st = model3["joined"].get(rid, {})
        return {
            "in_whoami_management_room": rid == mgmt,
            "name": st.get(("m.room.name", ""), {}).get("name"),
            "topic": st.get(("m.room.topic", ""), {}).get("topic"),
            "creator": st.get(("m.room.create", ""), {}).get("creator"),
            "members": {k: c.get("membership") for (t, k), c in st.items() if t == "m.room.member"},
            "event_types": sorted({t for (t, _k) in st}),
        }
    findings["rooms_without_bridge_info"] = [describe(rid) for rid in other_rooms]
    say("rooms without bridge info: " + show(findings["rooms_without_bridge_info"], 3000))
    record("bridged chats exist", len(portals) >= expected_portals,
           f"{len(portals)} bridged rooms (expected {expected_portals}), {len(other_rooms)} other room(s) the user was invited to")
    findings["portal_count"] = len(portals)
    stages["3_all_joined"] = {
        "bridged_rooms_joined": memberships(model3, portals),
        "portals_with_space_parent": sum(
            any(t == "m.space.parent" and k == space_id for (t, k) in model3["joined"].get(r, {})) for r in portals),
        "portal_state_event_types": sorted({t for r in portals for (t, _k) in model3["joined"].get(r, {})}),
        "sdk_model_filters": sdk_space_filters(model3),
    }

    # Stage 4: the same, through sliding sync, which is what the Rust SDK really uses. The request asks
    # for the state the SDK asks for (room_list_service DEFAULT_REQUIRED_STATE, the space-related part).
    ss = sliding_sync_model(hs, token)
    if ss is None:
        stages["4_sliding_sync"] = {"supported": False}
        record("sliding sync (MSC4186) request", False, "endpoint not available on this homeserver")
    else:
        stages["4_sliding_sync"] = {"supported": True, "endpoint": ss["endpoint"], "rooms": len(ss["joined"]),
                                    "sdk_model_filters": sdk_space_filters(ss)}
        record("sliding sync (MSC4186) request", True, f"{ss['endpoint']}, {len(ss['joined'])} rooms")
    findings["stages"] = stages

    head("Answers")
    wf = findings["whoami_final"]

    def covers(filters):
        hit = [f for f in filters if f["space"] == space_id and f["level"] == 0]
        return bool(hit) and set(portals) <= set(hit[0]["descendants"])

    answers = {
        "whoami_space_room": bool(wf.get("logins[].space_room")),
        "whoami_bridge_bot": bool(wf.get("bridge_bot")),
        "whoami_management_room": bool(wf.get("management_room")),
        "whoami_network": bool(wf.get("network")),
        "whoami_login_flows": bool(wf.get("login_flows")),
        "space_contains_rooms": bool(portals) and set(portals) <= set(child_ids),
        "space_child_count": len(child_ids),
        "portals_have_space_parent": stages["3_all_joined"]["portals_with_space_parent"],
        "user_auto_joined_to_space": stages["1_invited_only"]["space_membership"] == "joined",
        "filters_when_only_invited": len(stages["1_invited_only"]["sdk_model_filters"]),
        "filters_show_space_after_joining_space": any(f["space"] == space_id for f in stages["2_space_joined"]["sdk_model_filters"]),
        "space_filters_cover_all_rooms": covers(stages["3_all_joined"]["sdk_model_filters"]),
        "sliding_sync_filters_cover_all_rooms": covers(stages["4_sliding_sync"].get("sdk_model_filters", [])),
    }
    findings["answers"].update(answers)
    say(show(answers))
    say()
    say("stages: " + show(stages, 8000))


def sliding_sync_model(hs, token):
    """One MSC4186 sliding sync request shaped like the SDK's room list, reduced to the same model."""
    body = {
        "conn_id": "rig-check",
        "lists": {"all": {
            "ranges": [[0, 49]],
            "timeline_limit": 1,
            "required_state": [["m.room.create", ""], ["m.room.name", ""], ["m.space.parent", "*"], ["m.space.child", "*"]],
        }},
    }
    for path in ("/_matrix/client/unstable/org.matrix.simplified_msc3575/sync", "/_matrix/client/v5/sync"):
        status, resp = http("POST", f"{hs}{path}?timeout=0", body, token, timeout=60)
        if status == 200 and isinstance(resp, dict):
            joined = {}
            for rid, room in resp.get("rooms", {}).items():
                state = {}
                for ev in room.get("required_state", []) + [e for e in room.get("timeline", []) if "state_key" in e]:
                    state[(ev["type"], ev["state_key"])] = ev.get("content", {})
                joined[rid] = state
            return {"joined": joined, "invited": {}, "endpoint": path}
        say(f"sliding sync at {path}: HTTP {status}: {show(resp, 300)}")
    return None


if __name__ == "__main__":
    main()
