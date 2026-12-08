# Copyright (c) 2026 gureet
#
# SPDX-License-Identifier: AGPL-3.0-only
# Please see LICENSE files in the repository root for full details.

"""M7: hand-made bridge rooms on the running rig, for the badge, chip and hiding checks.

dummybridge makes no communities, nested spaces or legacy rooms, so this script makes them by posing as the bridge's
bot: it calls the homeserver with the appservice token from .rig/bridge/registration.yaml and the `user_id` masquerade
parameter. The shapes are copied by hand from mautrix-go's bridge info (`m.bridge` and `uk.half-shot.bridge` with
`bridgebot`, `creator`, `protocol`, `network`, `channel`) and from the Discord rewrite's layout (guild space, category
space, chat). They are NOT produced by a real bridge.

For the user given by --user (already logged in to the test bridge, so it has a personal bridge space):

1. "Fixture community", a space the bot made under the personal space, with two chats whose bridge info names the
   community as `network`.
2. "Fixture invited community" with one chat, where the user is only invited by the bot. Also made, under their own
   personal spaces, for every --also-invite user. The app (or the registry in the rig test) must join and accept them.
3. "Fixture guild" > "Fixture category" > "Fixture guild chat", two spaces deep, as a Discord server with categories.
4. "Fixture spoof chat", made by an ordinary user, whose bridge info names the real bot and claims WhatsApp. It must
   get no badge. "Fixture outsider space", made by the same user, claims the personal space as its parent and holds
   "Fixture outsider chat": the registry must not follow it.
4b. "Fixture self-named chat" (M7 audit, finding 12), made by the same ordinary user of the user's own server, whose
   bridge info names that user as `bridgebot` (so sender and bot match, on the right server): one event claims the
   bridge's own protocol, another a new network, "Fixture fake network". It must get no badge, and no chip may come of it.
5. Two direct rooms with the bot and no name: one left as an invite, one joined (and listed in m.direct).
6. "Fixture legacy chat", made by the bot outside every space, with only the legacy `uk.half-shot.bridge` event:
   only the bridge info reader can label it.
7. "Fixture plain chat", an ordinary Matrix room with no bridge info.

--mode smoke joins the user to everything but the invites (the smoke user stands in for double puppeting).
--mode rig leaves the tree's rooms (1 to 3) as invites, so the rig test can check that the registry accepts them, and
joins the user to the rest.

It also answers M7 Part 0.2 for the user: whether GET /rooms/{id}/state answers for a joined bridged chat, the event
types it holds (types and state-key shapes only, never contents), and what the bridge puts in `protocol`.

Prints room names (test data), never tokens. Writes KEY=VALUE lines to --out (git-ignored, under .rig/).
"""

import argparse
import os
import sys
import time
import urllib.parse

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

from rig_checks import RigFailure, http, mask, prov, register, show  # noqa: E402
from rig_user import find_bridge, sync_rooms  # noqa: E402

BRIDGE_TYPE = "m.bridge"
LEGACY_TYPE = "uk.half-shot.bridge"

COMMUNITY = "Fixture community"
COMMUNITY_CHATS = ["Fixture community chat 1", "Fixture community chat 2"]
INVITED_COMMUNITY = "Fixture invited community"
INVITED_CHAT = "Fixture invited chat"
GUILD = "Fixture guild"
CATEGORY = "Fixture category"
GUILD_CHAT = "Fixture guild chat"
SPOOF_CHAT = "Fixture spoof chat"
OUTSIDER_SPACE = "Fixture outsider space"
OUTSIDER_CHAT = "Fixture outsider chat"
SELF_NAMED_CHAT = "Fixture self-named chat"
FAKE_NETWORK = "Fixture fake network"
LEGACY_CHAT = "Fixture legacy chat"
PLAIN_CHAT = "Fixture plain chat"


def say(msg):
    print(msg, flush=True)


def q(text):
    return urllib.parse.quote(text, safe="")


def regex_escape(text):
    """Maestro matches texts as regular expressions: escape what a name may contain."""
    return "".join("\\" + c if c in ".^$*+?()[]{}|\\" else c for c in text)


def read_registration(path):
    """The two values needed from the bridge's registration, without a YAML library."""
    values = {}
    with open(path) as fh:
        for line in fh:
            key, sep, value = line.partition(":")
            if sep and key.strip() in ("as_token", "sender_localpart"):
                values[key.strip()] = value.strip().strip("'\"")
    if "as_token" not in values or "sender_localpart" not in values:
        raise RigFailure(f"registration at {path} has no as_token or sender_localpart")
    mask(values["as_token"])
    return values["as_token"], values["sender_localpart"]


class Actor:
    """Someone calling the client API: a user with its own token, or the bot through the appservice token."""

    def __init__(self, hs, user_id, token, masquerade=False):
        self.hs, self.user_id, self.token, self.masquerade = hs, user_id, token, masquerade

    def call(self, method, path, body=None):
        url = f"{self.hs}/_matrix/client/v3{path}"
        if self.masquerade:
            url += ("&" if "?" in url else "?") + "user_id=" + q(self.user_id)
        return http(method, url, body, self.token)

    def must(self, method, path, body=None, what=""):
        status, resp = self.call(method, path, body)
        if status != 200:
            raise RigFailure(f"{what or path} as {self.user_id}: HTTP {status}: {show(resp, 300)}")
        return resp


def login_or_register(hs, localpart, password, reg_token):
    status, resp = http("POST", f"{hs}/_matrix/client/v3/login", {
        "type": "m.login.password",
        "identifier": {"type": "m.id.user", "user": localpart},
        "password": password,
        "initial_device_display_name": "rig-fixtures",
    })
    if status == 200:
        mask(resp["access_token"])
        return resp["access_token"], resp["user_id"]
    return register(hs, localpart, password, reg_token)


def bridge_info(bot, protocol, channel, parent=None):
    """bridgev2's bridge info, as mautrix-go builds it (bridgev2/portal.go, getBridgeInfo). `protocol` is copied from
    one of the bridge's own chats, so the fixtures carry the same protocol ID as the real ones."""
    content = {
        "bridgebot": bot,
        "creator": bot,
        "protocol": protocol,
        "channel": {"id": channel.lower().replace(" ", "-"), "displayname": channel},
    }
    if parent:
        content["network"] = {"id": parent.lower().replace(" ", "-"), "displayname": parent}
    return content


def create_room(actor, server, name, space=False, parent=None, info_events=(), invite=(), is_direct=False):
    initial_state = []
    if parent:
        initial_state.append({"type": "m.space.parent", "state_key": parent, "content": {"via": [server], "canonical": True}})
    for event_type, state_key, content in info_events:
        initial_state.append({"type": event_type, "state_key": state_key, "content": content})
    body = {"preset": "private_chat", "initial_state": initial_state, "invite": list(invite)}
    if name:
        body["name"] = name
    if space:
        body["creation_content"] = {"type": "m.space"}
    if is_direct:
        body["is_direct"] = True
    room_id = actor.must("POST", "/createRoom", body, f"create {name or 'direct room'}")["room_id"]
    if parent:
        actor.must("PUT", f"/rooms/{q(parent)}/state/m.space.child/{q(room_id)}", {"via": [server]}, f"link {name} to its parent")
    return room_id


def join(actor, room_id, name):
    actor.must("POST", f"/join/{q(room_id)}", {}, f"join {name}")


def state_key_shape(key):
    return "empty" if key == "" else f"{len(key)} characters"


def part_0_2(user, bot_actor, space):
    """M7 Part 0.2: what /state answers for a joined bridged chat. Types and shapes only.
    Returns the `protocol` object of the first `m.bridge` event found, or None."""
    children = bot_actor.must("GET", f"/rooms/{q(space)}/state", what="read the personal space")
    chats = [e["state_key"] for e in children if e.get("type") == "m.space.child" and e.get("content")]
    say(f"Part 0.2: the personal space lists {len(chats)} chats")
    for reader, label in ((user, "user"), (bot_actor, "bot")):
        for chat in chats:
            status, events = reader.call("GET", f"/rooms/{q(chat)}/state")
            if status != 200 or not isinstance(events, list):
                say(f"Part 0.2: GET /state as the {label}: HTTP {status}")
                continue
            types = sorted({e.get("type", "") for e in events})
            say(f"Part 0.2: GET /state as the {label}: HTTP 200, {len(events)} events, types {types}")
            for event in events:
                if event.get("type") in (BRIDGE_TYPE, LEGACY_TYPE):
                    protocol = event.get("content", {}).get("protocol", {})
                    say(f"Part 0.2: {event['type']} state key {state_key_shape(event.get('state_key', ''))}, "
                        f"sender is bridgebot {event.get('sender') == event.get('content', {}).get('bridgebot')}, "
                        f"protocol id {protocol.get('id')!r}, displayname {protocol.get('displayname')!r}, "
                        f"avatar_url {'present' if protocol.get('avatar_url') else 'absent'}, "
                        f"network {'present' if 'network' in event.get('content', {}) else 'absent'}")
            bridge_events = [e for e in events if e.get("type") == BRIDGE_TYPE and isinstance(e.get("content", {}).get("protocol"), dict)]
            return dict(bridge_events[0]["content"]["protocol"]) if bridge_events else None
    say("Part 0.2: no chat state could be read")
    return None


def personal_space(bridge, user_id, token):
    deadline = time.time() + 120
    while time.time() < deadline:
        for api in ("v4", "v3"):
            status, who = prov(bridge, f"/{api}/whoami", user_id, token)
            if status == 200 and isinstance(who, dict):
                break
        else:
            raise RigFailure(f"whoami failed for {user_id}: HTTP {status}")
        spaces = [login.get("space_room") for login in who.get("logins", []) if login.get("space_room")]
        if spaces:
            return who, spaces[0]
        time.sleep(3)
    raise RigFailure(f"{user_id} has no personal bridge space")


def set_direct(user, other, room_id):
    path = f"/user/{q(user.user_id)}/account_data/m.direct"
    status, current = user.call("GET", path)
    direct = current if status == 200 and isinstance(current, dict) else {}
    direct.setdefault(other, [])
    if room_id not in direct[other]:
        direct[other].append(room_id)
    user.must("PUT", path, direct, "set m.direct")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--homeserver", default="http://localhost:8008")
    ap.add_argument("--registration", default=os.path.join(HERE, "..", ".rig", "bridge", "registration.yaml"))
    ap.add_argument("--user", required=True, help="localpart of the user the fixtures are for")
    ap.add_argument("--also-invite", action="append", default=[], help="localparts that also get an invited community")
    ap.add_argument("--mode", choices=("smoke", "rig"), required=True)
    ap.add_argument("--out", required=True)
    args = ap.parse_args()
    hs = args.homeserver.rstrip("/")
    reg_token = os.environ.get("RIG_REG_TOKEN", "")
    password = os.environ.get("RIG_USER_PASSWORD", "")
    if not reg_token or not password:
        raise RigFailure("RIG_REG_TOKEN and RIG_USER_PASSWORD must be set (source .rig/env)")
    mask(password)
    mask(reg_token)

    as_token, bot_localpart = read_registration(args.registration)
    bridge = find_bridge(hs)
    token, user_id = login_or_register(hs, args.user, password, reg_token)
    server = user_id.split(":", 1)[1]
    user = Actor(hs, user_id, token)
    outsider_token, outsider_id = login_or_register(hs, "outsider", password, reg_token)
    outsider = Actor(hs, outsider_id, outsider_token)

    who, space = personal_space(bridge, user_id, token)
    network = who.get("network", {}) or {}
    network_id = network.get("network_id") or ""
    network_name = network.get("displayname") or network_id
    # mautrix's registration has a random sender_localpart; the bot is a user in the appservice's namespace, named by
    # whoami's bridge_bot. Pose as that user with the masquerade parameter.
    bot_id = who.get("bridge_bot") or f"@{bot_localpart}:{server}"
    bot = Actor(hs, bot_id, as_token, masquerade=True)
    if not network_id:
        raise RigFailure("the bridge's whoami has no network_id")
    say(f"network {network_id!r} ({network_name!r}), bot {bot_id}, user {user_id}")

    # The masquerade must work, or items 1 to 3 lose their "the bot made it" proof (brief Part 6).
    status, who_bot = bot.call("GET", "/account/whoami")
    if status != 200 or who_bot.get("user_id") != bot_id:
        raise RigFailure(f"the homeserver refused the appservice masquerade: HTTP {status}: {show(who_bot, 200)}")
    say("the homeserver accepts the appservice token with user_id: the fixtures are made by the bot itself")

    protocol = part_0_2(user, bot, space)
    if protocol and protocol.get("id"):
        say(f"the fixtures copy the bridge's protocol: id {protocol['id']!r}")
    else:
        protocol = {"id": network_id, "displayname": network_name}
        say(f"no bridge info found in the bridge's chats; the fixtures use whoami's network_id {network_id!r}")

    def info(channel, parent=None):
        content = bridge_info(bot_id, protocol, channel, parent)
        key = f"fixture/{content['channel']['id']}"
        return [(BRIDGE_TYPE, key, content), (LEGACY_TYPE, key, content)]

    tree_joins = []  # (room, name) the smoke user joins and the rig user is left invited to
    other_joins = []

    # 1. A community with two chats.
    community = create_room(bot, server, COMMUNITY, space=True, parent=space, invite=[user_id])
    tree_joins.append((community, COMMUNITY))
    community_chats = []
    for name in COMMUNITY_CHATS:
        room = create_room(bot, server, name, parent=community, info_events=info(name, COMMUNITY), invite=[user_id])
        community_chats.append(room)
        tree_joins.append((room, name))

    # 2. An invited community, for the user and every --also-invite user, under each one's personal space.
    invited = {}
    for localpart in [args.user, *args.also_invite]:
        other_token, other_id = (token, user_id) if localpart == args.user else login_or_register(hs, localpart, password, reg_token)
        _, other_space = personal_space(bridge, other_id, other_token)
        inv_space = create_room(bot, server, INVITED_COMMUNITY, space=True, parent=other_space, invite=[other_id])
        inv_chat = create_room(bot, server, INVITED_CHAT, parent=inv_space, info_events=info(INVITED_CHAT, INVITED_COMMUNITY), invite=[other_id])
        invited[localpart] = (inv_space, inv_chat)

    # 3. Guild > category > chat.
    guild = create_room(bot, server, GUILD, space=True, parent=space, invite=[user_id])
    category = create_room(bot, server, CATEGORY, space=True, parent=guild, invite=[user_id])
    guild_chat = create_room(bot, server, GUILD_CHAT, parent=category, info_events=info(GUILD_CHAT, CATEGORY), invite=[user_id])
    tree_joins += [(guild, GUILD), (category, CATEGORY), (guild_chat, GUILD_CHAT)]

    # 4. The spoof: an ordinary user's room whose bridge info names the real bot and claims WhatsApp.
    spoof_content = {
        "bridgebot": bot_id,
        "creator": bot_id,
        "protocol": {"id": "whatsapp", "displayname": "WhatsApp"},
        "channel": {"id": "spoof", "displayname": SPOOF_CHAT},
    }
    spoof = create_room(outsider, server, SPOOF_CHAT, info_events=[(BRIDGE_TYPE, "fixture/spoof", spoof_content)], invite=[user_id])
    outsider_space = create_room(outsider, server, OUTSIDER_SPACE, space=True, parent=None, invite=[user_id])
    # Claims the personal space as its parent; the outsider cannot add itself as a child there.
    outsider.must("PUT", f"/rooms/{q(outsider_space)}/state/m.space.parent/{q(space)}", {"via": [server], "canonical": True},
                  "claim the personal space")
    outsider_chat = create_room(outsider, server, OUTSIDER_CHAT, parent=outsider_space, invite=[user_id])
    other_joins += [(spoof, SPOOF_CHAT), (outsider_space, OUTSIDER_SPACE), (outsider_chat, OUTSIDER_CHAT)]

    # 4b. A local user who names themself as the bridge bot: the sender is the named bot, on the user's own server.
    # One event claims the bridge's own protocol (its badge), the other a network of its own (a new chip). The app keeps
    # one event per bot and type, so they use one type each, and both reach the trust rule.
    self_claims_bridge = bridge_info(outsider_id, protocol, SELF_NAMED_CHAT)
    self_claims_new = bridge_info(outsider_id, {"id": "fixture-fake", "displayname": FAKE_NETWORK}, SELF_NAMED_CHAT)
    self_named = create_room(outsider, server, SELF_NAMED_CHAT, invite=[user_id], info_events=[
        (BRIDGE_TYPE, "fixture/self-a", self_claims_bridge),
        (LEGACY_TYPE, "fixture/self-b", self_claims_new),
    ])
    other_joins.append((self_named, SELF_NAMED_CHAT))

    # 5. Direct rooms with the bot: one invite, one joined.
    bot_dm_invite = create_room(bot, server, None, invite=[user_id], is_direct=True)
    bot_dm = create_room(bot, server, None, invite=[user_id], is_direct=True)
    other_joins.append((bot_dm, "the bot's direct room"))

    # 6. The legacy-shaped chat, outside every space.
    legacy_content = bridge_info(bot_id, protocol, LEGACY_CHAT)
    legacy = create_room(bot, server, LEGACY_CHAT, info_events=[(LEGACY_TYPE, "fixture/legacy", legacy_content)], invite=[user_id])
    other_joins.append((legacy, LEGACY_CHAT))

    # 7. A plain Matrix room.
    plain = create_room(outsider, server, PLAIN_CHAT, invite=[user_id])
    other_joins.append((plain, PLAIN_CHAT))

    # Wait for the invites, then join.
    wanted = {room for room, _ in tree_joins + other_joins}
    deadline = time.time() + 60
    while True:
        joined, pending = sync_rooms(hs, token)
        if wanted <= (joined | pending):
            break
        if time.time() > deadline:
            raise RigFailure(f"{len(wanted - joined - pending)} fixture invites did not arrive")
        time.sleep(2)
    to_join = other_joins + (tree_joins if args.mode == "smoke" else [])
    for room, name in to_join:
        join(user, room, name)
    set_direct(user, bot_id, bot_dm)
    set_direct(user, bot_id, bot_dm_invite)

    status, profile = http("GET", f"{hs}/_matrix/client/v3/profile/{q(bot_id)}/displayname")
    bot_name = profile.get("displayname") if status == 200 and isinstance(profile, dict) else None
    bot_name = bot_name or bot_id

    joined, pending = sync_rooms(hs, token)
    say(f"fixtures made for {user_id} ({args.mode}): joined {len(wanted & joined)}, invited {len(wanted & pending)}; "
        f"invited communities also for {args.also_invite or 'nobody else'}; the bot's name is {bot_name!r}")
    say(f"names: {[COMMUNITY, *COMMUNITY_CHATS, INVITED_COMMUNITY, INVITED_CHAT, GUILD, CATEGORY, GUILD_CHAT]} (tree), "
        f"{[SPOOF_CHAT, OUTSIDER_SPACE, OUTSIDER_CHAT, SELF_NAMED_CHAT, LEGACY_CHAT, PLAIN_CHAT]} (others)")

    os.makedirs(os.path.dirname(os.path.abspath(args.out)), exist_ok=True)
    if args.mode == "smoke":
        lines = {
            "SMOKE_NETWORK_NAME": regex_escape(network_name),
            "SMOKE_FIX_COMMUNITY_CHAT1": COMMUNITY_CHATS[0],
            "SMOKE_FIX_COMMUNITY_CHAT2": COMMUNITY_CHATS[1],
            "SMOKE_FIX_INVITED_CHAT": INVITED_CHAT,
            "SMOKE_FIX_GUILD_CHAT": GUILD_CHAT,
            "SMOKE_FIX_LEGACY_CHAT": LEGACY_CHAT,
            "SMOKE_FIX_SPOOF_CHAT": SPOOF_CHAT,
            "SMOKE_FIX_SELF_NAMED_CHAT": SELF_NAMED_CHAT,
            "SMOKE_FIX_OUTSIDER_CHAT": OUTSIDER_CHAT,
            "SMOKE_FIX_FAKE_NETWORK": FAKE_NETWORK,
            "SMOKE_FIX_PLAIN_CHAT": PLAIN_CHAT,
            "SMOKE_BOT_NAME": regex_escape(bot_name),
        }
    else:
        lines = {
            "RIG_NETWORK_ID": network_id,
            "RIG_FIX_PROTOCOL_ID": protocol["id"],
            "RIG_BOT_USER_ID": bot_id,
            "RIG_FIX_COMMUNITY": community,
            "RIG_FIX_COMMUNITY_CHATS": ",".join(community_chats),
            "RIG_FIX_INVITED_COMMUNITY": invited[args.user][0],
            "RIG_FIX_INVITED_CHAT": invited[args.user][1],
            "RIG_FIX_GUILD": guild,
            "RIG_FIX_CATEGORY": category,
            "RIG_FIX_GUILD_CHAT": guild_chat,
            "RIG_FIX_SPOOF": spoof,
            "RIG_FIX_SELF_NAMED": self_named,
            "RIG_FIX_OUTSIDER_SPACE": outsider_space,
            "RIG_FIX_OUTSIDER_CHAT": outsider_chat,
            "RIG_FIX_LEGACY": legacy,
            "RIG_FIX_PLAIN": plain,
            "RIG_FIX_BOT_DM": bot_dm,
        }
    with open(args.out, "w") as fh:
        fh.write("".join(f"{k}={v}\n" for k, v in lines.items()))
    os.chmod(args.out, 0o600)
    say(f"fixture settings written to {args.out}")


if __name__ == "__main__":
    try:
        main()
    except RigFailure as err:
        print(f"make_fixtures failed: {err}", file=sys.stderr, flush=True)
        sys.exit(1)
