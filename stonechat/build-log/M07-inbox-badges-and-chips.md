# M07 Inbox badges and chips

Status: done (the owner's audit, Neon, and two Fable 5.2 audits are fixed below; the owner approved the merge once CI is green)
Date: 2026-12-08
Branch and pull request: `m/07-inbox-badges-and-chips`, [pull request 11](https://github.com/gureetk/stonechat-android/pull/11)
Upstream base: Element X v26.11.1, `stonechat` at `61e17fe` (M5 merged; M4 and M6 before it)

## Result

Every chat row in the inbox can now carry an 18 dp network badge at the avatar's bottom right: the bridge's icon cut to a circle, or the network's first letter on a neutral disc when the bridge gave no icon or it fails to load. The badge has a 2 dp ring in the canvas colour and the network's name as its content description. Plain Matrix chats get no badge. Invites get no badge.

Above the list, as its sticky header, is a row of chips: All, Unread, then one per network. All clears the filter, Unread is a toggle, a network chip is single choice, and Unread and one network can be on together. A filter with no chats shows "No chats match this filter" and a "Show all" button. An empty account still shows M5's "No chats yet" (never the filter line).

The bridges' plumbing is hidden: the management rooms the registry reports, a direct room whose only other member is a bridge bot, and an invite from a bridge bot to a room with no name of its own (or the bot's name) where no one but a bot is known. Hidden rooms stay reachable by a notification or a link.

A long press on a chat row (not an invite) opens a small sheet titled with the chat's name. Its one item, Network, shows the badge's name and where it came from ("Detected from the bridge", "Set by you", "From the bridge space") or "None". Tapping it opens a choice: Automatic, each network, and "None (a plain Matrix chat)". A "Detect again" item shows for a chat with a badge or a tag.

Where the badge comes from, strongest first:

1. **The user's manual tag**, kept on the phone only (`stonechat-origin-manual.json` in the app's files).
2. **The bridge space tree**: the chats in a login's own bridge space (M3). The registry now also walks the spaces inside it that the network's bot created, to four levels (a WhatsApp community, a Discord guild and its categories), to find the bot's chat invites there and accept them. Since the second audits, the chats in those deeper spaces get their badge from their bridge info (item 3), not from the walk, because the walk's "the bot created it" can be forged (finding B1 below).
3. **The room's bridge info** (`m.bridge`, or the legacy `uk.half-shot.bridge`), read over HTTP from the user's own homeserver with the user's token, for rooms on screen and the next 20, two at a time. Accepted only when the event's sender is its `bridgebot`, that bot is on the user's own server, **and that bot is the bot of a network the registry knows, whose network ID or bridge type is the event's `protocol.id`** (since the audit fixes; checked against the registry every time the badges are computed). Answers are cached (`stonechat-origins.json` in the cache folder): found for 90 days, none for 30, not readable for 1.
4. Nothing: no badge.

Nothing Discord-specific was built: only an unreleased bridgev2 Discord bridge is in scope, and the tree walk and the bridge info reader are the code that would handle it.

## How it was verified

CI rounds on pull request 11:

- **Round 1, `c36e1e72`** (the networks and inbox code, no fixtures yet):
  - **Build fdroid debug APK**: the APK built. All inbox unit tests passed (`InboxPresenterTest` 12, `InboxDataSourceTest` 11, `InboxHideRulesTest` 6, `InboxRowFactoryTest` 13, `InboxModelTest` 2, `NetworkChoicesTest` 3). The networks unit tests did not compile: `DefaultBridgeRegistryNestedTest` used `vararg` of `RoomId`, a value class, which Kotlin forbids. Fixed in round 2.
  - **Render** and **publish the previews**: green. Images on `ci-previews/M07`.
  - **Networks code against the rig**: failed at the same compile error.
  - The smoke job was superseded by round 2.
- **Round 2, `0fbd8ff0`** (adds the fixtures, the rig test and the smoke flows):
  - **Build fdroid debug APK**: built; inbox tests green again. Networks: 312 tests, 8 failed. `OriginStoreTest` did not start (`InvalidTestClassError`: its `runBlocking` bodies returned a value, so JUnit saw non-void test methods). Seven `DefaultRoomOriginsTest` cases failed because `advanceUntilIdle()` does not wait for background coroutines with delays, so the worker stopped at its pause after the first two requests. The log showed no failure messages (the reports are an artifact builders cannot download), so the cause was found by reading the code; the summary step now prints the first lines of each failure.
  - **Networks code against the rig**: `make_fixtures.py` stopped before making anything: mautrix's registration has a random `sender_localpart`, and the bot is a namespaced user. The script now poses as whoami's `bridge_bot`.
- **Round 3, `e081bc29`**:
  - **Build fdroid debug APK**: built; every unit test step green (networks, inbox, preferences, theme).
  - **Render** and **publish the previews**: green.
  - **Networks code against the rig**: the fixtures were made by the bot through the masquerade. The state client tests passed (legacy chat read and trusted, community chat's `network` read, spoof rejected with 1 untrusted event, plain chat 0 events, an invited-only room `NotReadable`). The registry test failed on one room: the outsider's space, which claims the bridge space as its parent, got the network's badge through M3's rule (every room in the login space's list), and nested spaces were badged too. Fixed in round 4: spaces get no badge, and nor does a room in the bridge space whose creators are known and exclude the bot.
  - **Emulator smoke test**: `smoker` 01, 02, 03 (with the M7 checks), 04 and 06 passed. 07_chips failed at its first step because 06 ends on Settings > Networks; it now goes back first. The invitee did not run (the run stops at the first failure).
  - **Part 0.2 answered**: `GET /rooms/{id}/state` answers 200 for the joined smoke user (15 events; types `com.beeper.room_features`, `io.element.functional_members`, `m.bridge`, `m.room.create`, `m.room.guest_access`, `m.room.history_visibility`, `m.room.join_rules`, `m.room.member`, `m.room.name`, `m.room.power_levels`, `m.room.topic`, `uk.half-shot.bridge`), and 403 for a user who is only invited. Both `m.bridge` and `uk.half-shot.bridge` are present with a 23-character state key, sender equal to `bridgebot`, `protocol.id` `beeper.com/dummy`, display name "Dummy", an avatar, and no `network`. **`protocol.id` is not whoami's `network_id` (`dummy`)**: it is the bridge type. Round 4 keeps `beeper_bridge_type` in the registry and matches bridge info against either.
- **Round 4, `75fbac0f`**: every check green.
  - **Build fdroid debug APK**: built. Networks: 326 tests, 0 failed, 5 skipped (the rig test, which skips itself outside the rig job). New or changed: `DefaultBridgeRegistryNestedTest` 14, `DefaultRoomOriginsTest` 14, `BridgeInfoTest` 13, `HomeserverStateClientTest` 8, `OriginStoreTest` 8, `NetworksStartupTest` 12. Inbox: 47 tests, 0 failed (`InboxPresenterTest` 12, `InboxDataSourceTest` 11, `InboxRowFactoryTest` 13, `InboxHideRulesTest` 6, `NetworkChoicesTest` 3, `InboxModelTest` 2). Preferences and theme steps green.
  - **Render** and **publish the previews**: green; images committed (below).
  - **Networks code against the rig** (`BridgeRigTest`, 5 tests, all ran). The fixtures copied the bridge's protocol (`beeper.com/dummy`). The registry joined the bridge space, the community, the invited community, the guild and the category in five refreshes, and accepted every chat from the bot: "after 5 refreshes: space JOINED, 7 chats, joined 7, outsider INVITED"; "chat invites seen: 12, from the bot: 12". The gateway's level 1 list of the guild holds the category and the guild chat ("2 rooms"), like the SDK. "nested: 4 of 4 chats badged, joined 8 of 8 tree rooms; outsider space JOINED, its chat badged false". State client: legacy chat read, trusted, verified, and "protocol beeper.com/dummy, network_id dummy, bridge type beeper.com/dummy: the legacy chat's badge is dummy"; community chat's `network` is "Fixture community"; spoof "trusted false, untrusted 1"; plain chat 0 bridge info events; a room the user is only invited to `NotReadable`.
  - **Rig, homeserver config default and low**: green (M2's protocol checks, unchanged).
  - **Emulator smoke test**: green for both users. `smoker`: 01_signin, 02_firstrun, 03_home, 04_open_chat, 06_networks, 07_chips passed. `invitee`: 01_signin, 02_firstrun (failed once on the known freeze at start, M4 open question 4, and passed on the automatic retry), 05_invitee_auto_join passed. The app's log: "bridge info: 5 requests, 1 found, 4 none, 0 skipped by creators".
- **Round 5, `1d9abfda`** (the fixes for the owner's audit, below): every check green on the first run.
  - **Build fdroid debug APK**: built. Networks: 365 tests, 0 failed, 5 skipped (the rig test). New or changed: `BridgeInfoTest` 20, `DefaultRoomOriginsTest` 24, `DefaultBridgeRegistryNestedTest` 19, `HomeserverStateClientTest` 14, `OriginStoreTest` 10, `BridgeRegistryStoreTest` 10, `ManualTagStoreTest` 5 (new), `SdkBridgeRoomGatewayTest` 5, `BridgeRegistryFactoryTest` 4. Inbox: 49 tests, 0 failed (`InboxHideRulesTest` 7, `InboxModelTest` 3, the rest as in round 4).
  - **Render** and **publish the previews**: green.
  - **Networks code against the rig** (`BridgeRigTest`, 5 tests, all ran). New: "self-named chat: Events, candidates 2 (protocols [beeper.com/dummy, fixture-fake]), labelled false, badge null, chips [dummy]": a chat a local user made, naming themself as `bridgebot`, gets no badge and no chip. Legacy chat: "candidates 1, protocol beeper.com/dummy, labelled dummy". Nested: "4 of 4 chats badged, joined 8 of 8 tree rooms; outsider space JOINED, its chat badged false".
  - **Rig, homeserver config default and low**: green.
  - **Emulator smoke test**: green for both users, no retry. `smoker`: 01 to 04, 06 and 07 passed; 03_home checks the fake network's name is nowhere on screen; 07_chips checks "Fixture self-named chat" is on no part of the list under the "Dummy" chip, and is found under All. `invitee`: 01, 02 and 05 passed.
  - **Found in the rig log, fixed in round 6**: the registry test took 15 refreshes instead of 5, each answering `spacesWaitingForRooms=1`. The audit fix for finding 16 counted every joined nested space without a list of its own as waiting, but the SDK lists rooms only for top-level spaces and their child spaces, so a Discord category (two levels down) never gets one: the app would have spent all its startup retries on every launch. Round 6 counts a nested space only when a login space lists it; new test in `DefaultBridgeRegistryNestedTest`.
- **Round 6, `9ead4487`**: every check green. Networks: 366 tests, 0 failed, 5 skipped (`DefaultBridgeRegistryNestedTest` 20); inbox 49, 0 failed. Rig: "after 5 refreshes: space JOINED, 7 chats, joined 7" (back from 15), nested and self-named lines as in round 5. Smoke: every flow passed for both users, no retry.
- **Round 7, `410c355c`** (the fixes for the two Fable audits): build and unit tests green: networks 374 tests, 0 failed, 5 skipped (`DefaultBridgeRegistryNestedTest` 22, `DefaultRoomOriginsTest` 26, `BridgeInfoTest` 21, `BridgeRegistryStoreTest` 11, `ManualTagStoreTest` 6, `SdkBridgeRoomGatewayTest` 6); inbox 49, 0 failed. Previews and both rig homeserver configs green. **Networks code against the rig failed**, and the fixed gate reported it ("MISSING, SKIPPED OR FAILED"): the self-named fixture's two claims were both `m.bridge` from one sender, and the app now keeps one event per bot and type, so only one reached the trust rule. Fixed in the fixture (one claim per type). Everything else in the rig passed: "after 5 refreshes: space JOINED, 3 chats"; "nested: 0 of 4 chats badged by the walk, 4 by bridge info, joined 8 of 8 tree rooms". The smoke run was superseded.
- **Round 8, `5fc3e9ef`**: build and unit tests green (networks 374, 0 failed, 5 skipped; inbox 49, 0 failed); both rig homeserver configs green. **Networks code against the rig** green, and the gate now says so: "Required class `BridgeRigTest`: ran, nothing skipped or failed"; "nested: 0 of 4 chats badged by the walk, 4 by bridge info, joined 8 of 8 tree rooms"; "self-named chat: candidates 2 (protocols [beeper.com/dummy, fixture-fake]), labelled false, badge null, chips [dummy]". **Emulator smoke test** green for both users, no retry: every flow passed, including `07_chips` with the community and guild chats found under the "Dummy" chip (now labelled by bridge info) and the outsider chat on no part of the list; the app's log: "bridge info: 10 requests, 6 found, 4 none". **Render the previews** failed before compiling: Gradle could not download the KSP plugin (`com.google.devtools.ksp` 2.3.12, unchanged, resolved in round 7), a download failure, not this change. The next commit (this log) runs every job again.

What the smoke job's screen dumps and flows show (round 4):

- 03_home: the chips row (`stonechat-inbox-chips`) with "All", "Unread" and "Dummy"; no "WhatsApp" chip from the spoof. Rows with `desc='Dummy'` (the badge's content description, shown as the letter "D", because the rig bridge's icon is not served to the emulator, see open question 3) for "Fixture invited chat", "Fixture guild chat", "Fixture community chat 1" and "2", and "Fixture legacy chat" (labelled by bridge info alone). No badge on "Fixture plain chat", "Fixture outsider chat" and "Fixture spoof chat". The bot's joined direct room ("Dummy bridge bot") is on no part of the list (`nowhere_in_list.yaml` checks five screens).
- 07_chips: with the "Dummy" chip on, the bridged chats, both community chats, the guild chat and the legacy chat are found; "Fixture plain chat" and "Fixture spoof chat" are on no part of the list. Then Unread with the network, Unread alone, and All brings the plain chat back.
- 05_invitee_auto_join: every "Accept" went away, and "Fixture invited chat" shows: the app joined the invited community and accepted its chat through the nested walk.

Rendered previews (Night), in `stonechat/build-log/img/M07/`:

- `stonechat_InboxView_Night_5.png`: badges: an icon badge (Element's sample image stands in for the bridge's icon), letter badges, a chat with no badge, a long network name; unread, muted and sending rows with badges. All selected.
- `_6`: Unread selected. `_7`: a network (WhatsApp) selected. `_8`: Unread and WhatsApp. `_9`: six networks, the row running off the screen's edge. `_10`: a filter with no chats ("No chats match this filter", "Show all"). `_11`: the long-press sheet ("Network: WhatsApp · Detected from the bridge", "Detect again").
- `stonechat_InboxRowMenuChoice_Night_0.png`: the network choice (Automatic, WhatsApp, Signal, Telegram, None).
- `stonechat_InboxRowMenuSheet_Night_0..2.png`: the sheet for a chat tagged "None · Set by you", for one labelled by the space tree ("From the bridge space"), and for one with no badge ("None", no "Detect again").
- `stonechat_NetworkBadgeEnlarged_Night_0.png`: the badge at four times its size on graphite: icon, letter, letter of a long name, each in its canvas-coloured ring.
- `stonechat_InboxView_Night_0..4.png`: M5's states, now with the chips row.

Not verified: anything on a real phone or a real WhatsApp bridge; a real bridge icon at 18 dp; a real WhatsApp community or a Discord server (the rig's are hand-made); the SDK's own space lists for nested spaces (the rig test uses an HTTP model of them; the emulator run uses the real SDK, and its nested chats were badged and accepted); how many requests the bridge info reader makes on a big account.

## Changes

New in `features/networks`:

- `api/.../RoomOrigins.kt`: `RoomOrigins`, `OriginSource`, `ManualTag`.
- `impl/.../origin/BridgeInfo.kt` (parser, trust rule, choice, text cleaning), `HomeserverStateClient.kt`, `OriginStore.kt`, `ManualTagStore.kt`, `DefaultRoomOrigins.kt`.
- `impl/.../di/SessionRoomOrigins.kt` (binding in the session scope).
- `test/.../FakeRoomOrigins.kt`.
- Changed: `BridgeRoomGateway` (`creators`, `isSpace`), `SdkBridgeRoomGateway`, `DefaultBridgeRegistry` (nested walk, nested accept), `BridgeRegistryStore` (nested index, file version still 1), `BridgeRegistryFactory` and `NetworksSession` (create the origins).
- Tests: `DefaultBridgeRegistryNestedTest` (14), `BridgeInfoTest`, `OriginStoreTest`, `HomeserverStateClientTest`, `DefaultRoomOriginsTest`, one more `NetworksStartupTest` case, and the rig test (`BridgeRigTest`, extended).

New in `features/inbox`:

- `components/NetworkBadge.kt`, `components/InboxChipsRow.kt`, `components/InboxRowMenuSheet.kt`, `datasource/InboxHideRules.kt`, `model/InboxChips.kt` (chips, `InboxFilters`), `model/InboxListIndexes.kt` (`INBOX_HEADER_ITEM_COUNT`).
- Changed: `InboxView` (sticky chips, filter-empty line, sheet, own visible-range effect), `InboxPresenter`, `InboxState`, `InboxEvent`, `InboxDataSource` (badge and hide step after the row cache, `updateFilter`, resolve), `InboxRow`, `InboxRowFactory`, `InboxRows` (badge, long press), strings, test tags, previews.
- Tests: `InboxHideRulesTest`, `InboxModelTest`, `NetworkChoicesTest`, and new cases in `InboxDataSourceTest` and `InboxPresenterTest`.

Rig and smoke:

- `stonechat/testrig/scripts/make_fixtures.py` (new). **The fixtures are hand-made**: their shapes are copied from mautrix-go's bridge info and the Discord rewrite's layout, not produced by a real bridge.
- `stonechat/smoke/flows/07_chips.yaml`, `flows/lib/to_top.yaml`, `flows/lib/nowhere_in_list.yaml` (new); `03_home`, `04_open_chat`, `05_invitee_auto_join`, `run_on_emulator.sh` and the smoke README changed.
- Workflows: `stonechat-build.yml` (the smoke job makes the fixtures), `stonechat-networks-rig.yml` (the rig job makes them).
- Second audits: `BridgeRoomGateway` (`roomFacts`, `RoomFacts`), `SdkBridgeRoomGateway`, `DefaultBridgeRegistry` (no nested chat badges, room facts kept, one walk at a time, candidate cap), `BridgeRegistryStore` (`nested_rooms` dropped), `DefaultRoomOrigins` (pause), `HomeserverStateClient` and `BridgeHttp` (`Retry-After`), `BridgeInfo` (candidates per bot, `passesSenderRule`), `ManualTagStore` and `SmallJsonFile` (`.bak`), `RoomOrigins` (comment), both workflows, `make_fixtures.py`, `07_chips.yaml`. No Element file.

Element files edited: none.

## Decisions

- **Split**: not split into M7a and M7b; everything fit in four CI rounds.
- **Chip colours** (no hex): selected `bgActionPrimaryRest` with `textOnSolidPrimary` in medium weight; others `bgSubtleSecondary` with `textPrimary` (no text token has the mockup's #D0D0D3). Badge ring `bgCanvasDefault`; letter badge fill `borderInteractiveSecondary` (#48484C at Night) with `textPrimary`, 10 sp medium.
- **Sticky header**: the chips are a `stickyHeader` item (key `stonechat-chips`). The list's top padding moved from `contentPadding` to the list's own padding, so the pinned chips stop under the top bar. Element's `OnVisibleRangeChangeEffect` takes the first visible item and the count, which goes wrong with a pinned header, so the inbox has its own effect that maps the visible indexes to row indexes (`InboxListIndexes.rowRange`, unit-tested). M5's scroll fix (`requestScrollToItem(0)` at the top) is unchanged: item 0 is now the chips, so the list stays at the top with the chips and the newest chat.
- **The filter is not touched until a chip is first used**, so M5's list keeps its original filter. After that, All sends an empty `RoomListFilter.all()`.
- **Empty state**: with any chip on, an empty list is the filter's ("No chats match this filter"), never M5's "No chats yet".
- **Spaces get no badge** and are not in `roomsOf`, and neither is a room in a login space's list whose creators are known and are not the network's bot alone (round 3 showed an outsider's space claiming the bridge space as its parent got M3's badge; "alone" since the audit fixes). Unknown creators keep M3's badge, so nothing changes for a chat whose info has not loaded.
- **Bridge type**: the registry keeps whoami's `beeper_bridge_type` (`Network.bridgeType`, saved as `bridge_type`) and the bridge info's `protocol.id` matches either it or `network_id` (Part 0.2 found they differ on the rig).
- **Registry file**: version stays 1; new keys `nested_spaces` (`nested_rooms`, written before the second audits, is no longer read or written), `not_badged_by_network` (was `not_badged` before the audit fixes, now ignored), `bridge_type` default to empty, so a file from M3 to M6 loads (tested).
- **Nested accept**: a joined nested space counts in `spacesJoined`, not `invitesAccepted`. Children of a community the user is not in count as `chatsWaitingForInvite`; M4's starter still stops after its six timed retries (`StartupConfig.retryDelaysMs`), tested with 5,000 such chats.
- **Hide rule for invites**: an invite is hidden when the inviter is a bridge bot, the room is not a space, its one hero is a bridge bot, and the room has no name of its own or the bot's name. Element's heroes are empty for any room that is not a direct chat with one other member, so this needs exactly one hero (audit finding 17; before the fix "every known hero" was true of any unnamed group). It leaves named bot invites (M4's declined and left chats) alone.
- **Row sheet**: `InboxRowMenuContent` takes a list of `InboxRowMenuItem`s (Network, Detect again) so M8 can add items. "Detect again" shows for a chat with a badge or a tag (also for a tree badge, where it only clears a tag; harmless).
- **`RoomOrigins.manualTagOf`** was added beyond the brief's interface, for the sheet's current choice.
- **Fixtures**: the bot is whoami's `bridge_bot`, posed as with the appservice token and `user_id` (mautrix's `sender_localpart` is random). The masquerade worked, so items 1 to 3 carry the "bot made it" proof. The fixtures copy the bridge's real `protocol` object. The spoof claims WhatsApp (`protocol.id` `whatsapp`), so a broken trust rule would show a "WhatsApp" chip, which 03_home checks is absent.
- **Smoke flows** find rows with `scrollUntilVisible` (the fixtures push the bridged chats down) and check absence on five screens (`flows/lib/nowhere_in_list.yaml`).
- **Test failures in the log**: `junit_summary.py --failures` prints the first lines of each failure, because builders cannot download the reports.
- **Size**: about 2,400 lines of production code against the brief's 1,800, mostly the origins (stores, client, worker) and the inbox composables. The audit fixes add about 300.
- **Audit fixes, the trust rule (differs from the brief)**: the brief let bridge info from a bot the registry does not know label a room, so a bridge whose discovery failed could still give badges and a chip. On a server with other users, any of them can name themself as `bridgebot` in their own room (audit finding 12), so bridge info now labels a room only with a network the registry knows, when the event's `bridgebot` is that network's bot and `protocol.id` is its `network_id` or bridge type. A network the registry does not know gets no chip from bridge info (a manual tag still can). The match is made in `combineOrigins` every time the badges are computed, against the registry as it is then, so the cache holds no decision that depends on the registry.
- **Audit fixes, the cache**: `stonechat-origins.json` is version 2 and keeps, per room, every event that passed the sender rule (sender is the named bot, on the user's server), at most 4, `m.bridge` first. A version 1 file is dropped and rebuilt (it held one event chosen with the registry of the moment). "None" means no event passed the sender rule, which does not depend on the registry.
- **Audit fixes, creators**: a room or nested space is the bot's only when the bot is its only creator (`madeOnlyBy`). The SDK's creators are the `m.room.create` sender plus room version 12's `additional_creators`. bridgev2 never sets `additional_creators` (mautrix-go read 2026-12-08: only its event types and power level code name them). **Corrected by the second audits (B1)**: this decision said the sender is always in the SDK's creators, so "only the bot" proves the bot sent the create event. That is wrong for a room first seen as an invite from another homeserver: the SDK keeps that server's unchecked create event, also after the join. So the creators now only choose where invites are looked for and take a badge away, never give one (decision "second audits, nested badges").
- **Audit fixes, the worker**: requests wait for both stores to load; a room is never asked about twice at once; the pause follows only rooms that were asked about; after a 429 no slot sends before its wait is over (at least 1 s, at most 60 s), and 10 in a row pause the requests (as 5 failures do; since the second audits a pause, not a stop for the run, see below). The cache file is written at most once every 2 s.

- **Second audits, nested badges (B1, owner chose "fix before merging")**: the report's smaller fix. Chats in nested spaces get no badge from the walk; their bridge info (read from the homeserver, tied to a registry network's bot) labels them as they come on screen. The walk still finds the bot's nested spaces, only to look for chat invites there, and an invite is accepted only from the network's bot. The cost is the brief's known gap for bridge-info rooms: a community's chats join the network chip as they are resolved, not all at once. Not chosen: confirming each nested chat's create event over `/state` (one request per chat, a new store); the smaller fix closes the hole with less new code. A unit test cannot show the attack (the fake gateway is what the registry trusts) and the rig has one homeserver; the tests show that no nested chat gets a badge from the walk, whatever its creators say.
- **Second audits, login-space chats keep M3's badge**: the audits suggested one rule for both paths. Not taken: giving every chat its badge from bridge info would drop M3's badges for every direct chat until it is on screen. A top-level login space's list holds only the rooms its own `m.space.child` events list (which only the bot writes) and spaces that claim it as parent (which get no badge). The remaining case is open question 9.
- **Second audits, pause instead of stop (differs from the brief)**: the brief asked that 5 failures in a row stop bridge info for the run. Both audits found a moment offline or an expired token would then end detection for days on a phone that keeps the app alive. Now 5 failures, or 10 rate limits, in a row pause every request for 5 minutes, doubling each time in a row up to an hour, reset by the first answer; "Detect again" ends a pause. Only a request that cannot be sent at all (no usable base URL or token) still stops for the run. A 429's `Retry-After` header (seconds) is read before the body's `retry_after_ms`.
- **Second audits, candidates**: at most one bridge info event per bot and type, then at most 8 (was 4 in all), so a user naming themself as the bot in many state keys cannot push the real bot's event out.
- **Second audits, the walk**: one SDK room info read per room for "is a space", creators and membership (was two), remembered for joined rooms (from the create event, which the SDK never replaces), at most 20,000; one walk at a time, so a slower walk never writes over a newer one; the SDK's space list bursts are conflated (each emission is the whole list); the membership pass looks at 10,000 candidates at most.
- **Second audits, manual tags**: a tag file the app cannot use (unreadable, too large, another version) is renamed to `.bak` before the first write instead of being overwritten.
- **Second audits, rig gate**: the step "Check that the rig test ran" had taken `tee`'s exit code since round 3 (no `pipefail`), so a skipped rig test passed. It now sets `pipefail`, and the rig job sets `RIG_REQUIRE_FIXTURES=1`, which fails the rig test when a fixture variable is missing instead of skipping the M7 checks. The build job's summary step sets `pipefail` too.

## Problems and open questions for the Director

1. **Hidden-invite rule after the audit**: only an unnamed bot invite whose one hero is a bridge bot is hidden. If the SDK gives an invite no heroes, the bridge's management-room invite shows as an invite until it is accepted or its members load. Check on H2 that the management room's invite (if one is pending) is hidden, and that a new WhatsApp direct chat invite shows.
2. **Index shift**: `roomList.updateVisibleRange` gets the visible range in rows after hiding; the SDK's list still has the hidden rooms. The shift is the number of hidden rooms above the range (a handful), so paging starts a little early or late. Harmless at a 60-room threshold.
3. **Rig badges show letters**: the rig bridge's icon is an `mxc://` URL the emulator could load through Tuwunel, but the dumps cannot show an image. The icon path is only checked in previews and on H2.
4. **The Unread chip** uses the SDK's `RoomListFilter.Unread`. A muted room with messages shows in it although M5's row does not highlight it; not changed.
5. **Not done (stretch)**: the background pass that resolves rooms outside the visible range. A network known only by bridge info lists the rooms resolved so far; on the rig every room fitted in the visible range plus 20, so nothing was left unresolved (the app's log: 5 requests for 5 candidate rooms).
6. **Discord**: no bridgev2 Discord release exists; nothing was run against it. When one does, check what `network` holds, whether the guild space hangs under the personal space, and how many requests a big server causes.
7. **The admin room on Tuwunel** is a normal room and stays (decision 6 of the brief).
8. **A network known only from bridge info** (a bridge whose discovery failed) no longer gets badges or a chip from bridge info (audit fixes, decision "the trust rule"). Its chats keep tree badges if the registry knew it before, and a manual tag still works. Worth a "badge from an unknown bridge" option for single-user servers? Not built.
9. **A bridge space filed under a space of the user's own**: the SDK then gives its list as every room below it, so the chats of a space that claims it as parent keep M3's badge unless their creators show someone else made it, and an invite from another homeserver can forge those (B1). It needs the user to file the bridge space themselves plus every condition of B1. A fix is to confirm such rooms' create events over `/state`; not done.
10. **Two bridges of one network** (two WhatsApp bridges): the nested walk and invite matching key the bot by network ID, so the second bridge's community invites are compared with the first bridge's bot and are not accepted. A function gap, not a trust one (both bots are registry bots). Key by bridge URL if this ever matters.
11. **Hide rule on a real server**: the fixtures mark the bot's invite as direct (`m.direct` and `is_direct`), so the smoke test proves the hide rule on a room the test made direct. Check on H2 that a real bot invite has one hero; if not, it shows as a row (the safe side). Same as open question 1.
12. **Refresh ladder**: a chat a bridge lists but never invites to keeps `needsAnotherRefresh` true, so each refresh series runs its bounded ladder (2 to 60 s). Unlikely with bridgev2; not changed.
13. **Outside M7, noticed by an audit**: if the logged-in node tree is recreated, a second session graph may be built while the first one's coroutines keep running. Not verified, not changed.

## Owner's audit (Gemini Neon, 2026-12-08): fixes

The audit read the code at `f8195268b` and ran the networks and inbox unit tests (all passed). Each finding was checked against the code at `6aa4ed7a` before it was fixed. Line numbers in the audit are as of `f8195268b`. Its summary calls the blockers "10 and 13"; they are 12 and 15 in its list.

| # | Severity | Finding | Outcome |
|---|---|---|---|
| 12 | blocker | A local user who is not the bot names themself as `bridgebot`: a known network's badge, a new chip, or an `m.bridge` that hides the real bot's legacy event | Confirmed. Fixed: bridge info labels a room only when its bot is a registry network's bot and `protocol.id` is that network's ID or bridge type (`trustedNetworkOf`, `labelOf`), in `combineOrigins` against the live registry; an unknown bot's event is skipped, so a known bot's legacy event still counts (decision "the trust rule"). Tests in `BridgeInfoTest`, `DefaultRoomOriginsTest`; rig fixture and smoke checks (19). |
| 15 | blocker | `computeNested` trusts a room whose `creators` contain the bot; v12 `additional_creators` lets anyone claim it | Confirmed. Fixed: the bot must be the only creator, for nested spaces, nested rooms and login-space chats (`madeOnlyBy`, decision "creators"). Test with co-created spaces, rooms and an invite. |
| 1 | should-fix | Blank token sent; token read and header not guarded | Fixed: blank or unusable token, or a token store that throws, sends nothing (`NotSent`), the message never logged. Tests: blank, empty, CR, LF, NUL, non-ASCII, throwing store. |
| 2 | should-fix | Room ID not checked; in release `..` leaves the path | Fixed: not a room ID (`MatrixPatterns`) or a dot segment: `StateAnswer.Refused`, no request, that room skipped for the run, others go on. Tests in release mode, and path, `%2F`, `?`, `#` and non-ASCII IDs staying one segment. |
| 3 | should-fix | No retry on 401 `M_UNKNOWN_TOKEN` | Fixed: one retry with a fresh token read. Test (and no retry for another 401). |
| 4 | should-fix | 429: endless, 0 ms waits, one slot paused | Fixed: one "not before" time for every slot, at least 1 s, 10 in a row stop the run. Tests. |
| 5 | should-fix | The same room asked twice at once | Fixed: rooms in flight are not queued or started again. Test. |
| 6 | should-fix | The pause follows rooms that needed no request | Fixed: no pause after those. Test (20 cached rooms cost no time). |
| 7 | should-fix | Requests before the manual tags load | Fixed: the worker waits for both stores. Test with a slow tag file. |
| 8 | should-fix | The cache file rewritten for every room | Fixed: written at most once every 2 s (session scope). Test. |
| 13 | should-fix | The choice and `verified` frozen at fetch time for 90 days; reload not checked again | Fixed: the cache keeps every candidate (decision "the cache"); the choice and the trust check run in `combineOrigins` each time, so a registry that loads late counts, a removed bridge takes its badges, and cached entries are checked again. Tests. |
| 16 | should-fix | Registry walk: no size cap, no file cap; nested space not yet listed not retried; flashes and mis-badges; no fallback for empty creators | Size: walk stops at 10,000 rooms per network, a saved registry over 16 MiB is not read; tests. Retry: a joined nested space that a login space lists, and the SDK has not listed yet, counts in `spacesWaitingForRooms` (a deeper one never gets a list of its own; round 6); tests. Badges: the index is rebuilt only after the walk saw new lists; login spaces and nested spaces never get a badge; rooms not badged are kept per network; tests. **Not taken**: a child space whose `isSpace` is unknown keeps M3's treatment (the SDK has no info on it, so the inbox does not show it, and the next walk places it); no fallback for empty creators (the SDK reads them from the create event for every room version; empty means not loaded yet, and the room is placed on a later walk). |
| 17 | should-fix | The invite rule hides any unnamed group invite from a bot (heroes are empty for non-direct rooms) | Confirmed in `RoomInfoExt.elementHeroes`. Fixed: exactly one hero, a bridge bot (decision "hide rule"); the test that locked in the old rule now checks the opposite. Open question 1. |
| 18 | should-fix | Manual tags can outgrow their read cap and be lost; no cap on load; empty cleaned values | Fixed: read cap 3 MiB (2,000 tags at their largest are about 2.2 MiB, tested); the newest 2,000 kept on load; a network that cleans to nothing drops the tag, a name that does becomes none. New `ManualTagStoreTest` (5 tests). |
| 24 | should-fix | Test gaps | Added: state client (URL with password, query, fragment; IDs; tokens; 401; a redirect to a second server; a planted Timber tree); the reader `createRoomOrigins` builds (session homeserver and token, release refuses cleartext; through the new `createHomeserverStateClient`); `creators()` and `isSpace()`; `ManualTagStore`; the worker (scope cancelled, 429s, in flight, load order, refused IDs); self-named bot and v12 creators; the depth test's fifth-level space now asserted unbadged; the hide rule. |
| 9 | nit | The creators check is not a defence | Agreed; it only saves requests. Said in `DefaultRoomOrigins`' comment. The trust rule no longer relies on anything it decides. |
| 10 | nit | Queue kept after leaving the inbox; a new chat at the top not resolved | Second part fixed: the inbox sends the range again when other rows come into it. **First part not taken**: the queue is at most the visible rows and 20 more, ends with the session, and finishing it is useful. |
| 11 | nit | "Too large" found by message text | Fixed: `AnswerTooLargeException`. |
| 14 | nit | No-break spaces kept; icon URL checked by `Char` | Fixed: spaces include `isSpaceChar`; the icon is checked by code point. Tests. |
| 19 | nit | No fixture for a local user naming themself as `bridgebot` | Added "Fixture self-named chat": an ordinary rig user names themself as `bridgebot`, claiming the bridge's protocol and a new network ("Fixture fake network"). The rig test checks it passes the sender rule but labels nothing and adds no chip; `03_home` checks there is no "Fixture fake network" chip; `07_chips` checks the network chip leaves it out and All shows it. |
| 20 | nit | A line over 160 characters | Fixed. |
| 21 | nit | Unneeded `!!` in `BridgeRigTest` | Fixed. |
| 22 | nit | `rowRange` counts the filter-empty line | Fixed: `rowRange` takes the row count. Tests. |
| 23 | nit | Duplicate "Not verified"; 13 for 14 tests | Fixed. |

The audit found no problem with scope, headers, the ledger (no Element file edited), dependencies, the fixtures' secrets or the workflows' fork safety.

CI for the fixes: rounds 5 and 6 in "How it was verified", all green on `9ead4487`.

## Second audits (Fable 5.2, 2026-12-08): fixes

Two audits of `9ead4487`: one focused on the Neon fixes (`M07-audit-report-fable.md`: B1, S1 to S3, nits 1 to 5) and one independent (`M07-audit-report-fable-independent.md`: S1 to S3, L1 to L8, nits 1 to 10). Both confirmed blocker 12 closed and agree on B1. Rows that name the same problem are merged.

| Finding | Severity | What | Outcome |
|---|---|---|---|
| B1 (indep. L4) | blocker | `madeOnlyBy` trusts creators that an invite from another homeserver can forge, kept by the SDK after the join: a stranger's room in a bot community could wear the badge | Fixed with the report's smaller fix (decision "second audits, nested badges"): nested chats get no badge from the walk, only from bridge info. Tests rewritten: no nested chat is badged by the walk whatever its creators; the rig test checks the community, invited and guild chats get their badge from bridge info (`OriginSource.BRIDGE_INFO`) and none from the registry. Old saved `nested_rooms` are ignored (test). Login-space path: decision "login-space chats keep M3's badge", open question 9. |
| indep. S1 | should-fix | The rig gate cannot fail (`tee` without `pipefail`); missing fixtures skip the M7 checks silently | Fixed: `set -o pipefail` in both workflows' summary steps; `RIG_REQUIRE_FIXTURES=1` in the rig job makes a missing fixture variable fail the rig test. |
| S1 (indep. S2) | should-fix | Five failures end bridge info for the whole run; "Detect again" then does nothing | Fixed: a pause of 5 minutes, doubling to an hour, reset by an answer; 10 rate limits pause the same way; "Detect again" ends a pause. Only "cannot be sent" still stops. Tests: pause and resume, growing pause, Detect again, 429 pause, not-sent stop. |
| S2 (indep. S3) | should-fix | Two full room info reads per room per walk; bursts of space lists | Fixed: one read (`BridgeRoomGateway.roomFacts`), remembered for joined rooms; the space list flow is conflated. Tests: a joined room is read once across walks, an invited one each time; the SDK gateway reads once. Not measured on a real account. |
| S3 | should-fix | The membership pass has no cap on candidates | Fixed: 10,000 at most, the rest logged and left for later. Test. |
| nit 1 (indep. L3) | nit | Self-named events can push the real bot's event out of the 4 candidates | Fixed: one per bot and type, then 8. Test with ten self-named events. |
| nit 2 | nit | Two bridges of one network share one bot entry | Not changed: open question 10. |
| nit 3 | nit | `protocol.id` comment said it is `network_id` | Fixed: it is the bridge type, either is accepted. |
| nit 4 | nit | `isTrustedBridgeInfo` is only half of the rule | Renamed `passesSenderRule`. |
| nit 5 | nit | Cached texts from unknown bots | Kept, never shown; Handoff 10 says to take texts only from the candidate `labelOf` chose. |
| indep. L1 | lower | "Automatic" can race with its own tag removal | Fixed: the skip reads the manual tags, not the combined sources that lag. No test: the existing single-threaded dispatcher cannot show the race. |
| indep. L2 | lower | Two walks can overwrite each other | Fixed: one walk at a time (`walkMutex`). |
| indep. L5 | lower | `Retry-After` ignored | Fixed: the header in seconds wins over the body. Test (seconds, a date, a negative value). |
| indep. L6 | lower | An unusable manual tag file is overwritten | Fixed: renamed to `.bak` before the first write. Test. |
| indep. L7 | lower | The hide rule depends on heroes for invites; the fixture marks the invite as direct | Not changed: open question 11 (H2). |
| indep. L8 | lower | A chat that never gets an invite runs each refresh ladder to its cap | Not changed: bounded; open question 12. |
| indep. nit 1 | nit | Smoke does not check the outsider chat under the chip | Added: `SMOKE_FIX_OUTSIDER_CHAT`, checked by `07_chips`. |
| indep. nit 2 | nit | Smoke proof of nested accept is partial | The rig test is the proof, and the gate can now fail (S1). |
| indep. nit 3 | nit | "Too large" remembered in memory only | Not changed: as the brief asked. |
| indep. nit 4 | nit | The `protocol.id` match adds little | Kept as defence in depth; no known bridge sets another value. |
| indep. nit 5 | nit | "Detect again" shows for tree badges | Not changed: already a decision ("Row sheet"). |
| indep. nit 6 | nit | `SubcomposeAsyncImage` per row | Not changed: a performance nit for H2 to judge. |
| indep. nit 7 | nit | Size estimate ignores JSON escaping | Not changed: the 5,000-room cap is the real limit. |
| indep. nit 8 | nit | Requests can start before the registry's saved index loads | Not changed: at most a request or two at a cold start. |
| indep. nit 9 | nit | The rig model takes parent claims from any joined room | Comment added in `HttpRoomGateway`. |
| indep. nit 10 | nit | Outside M7: a second session graph | Open question 13. |

The fixes add about 160 lines of production code net (244 added, 86 removed) and about 190 of tests.

## For the next hand test

On a phone with a real account (H2), in order:

1. Open the inbox. WhatsApp chats show a small WhatsApp badge at the avatar's bottom right; the icon is readable at 18 dp and the dark ring separates it from the avatar. Plain Matrix chats have none.
2. The WhatsApp bridge's management room and the bot's direct chat are gone from the list.
3. In a WhatsApp community: its chats show the badge once they have been on screen (it comes from their bridge info), and a long press says "Detected from the bridge". Tap the WhatsApp chip: the community chats that have been on screen stay in the list.
4. Tap "Unread", then the WhatsApp chip: only unread WhatsApp chats. Tap "All": everything is back.
5. Long-press a chat whose badge is wrong or missing: the sheet shows "Network" and its source. Choose WhatsApp: the badge appears, and the sheet now says "Set by you". Choose Automatic: it goes back to what was detected.
6. Leave a bridged chat: it does not come back after a restart.
7. A new direct chat on WhatsApp: its invite (or the chat, if already accepted) shows in the list.

## Handoff

1. Header items: the chips are a `stickyHeader` in `InboxView.RowList`. M8's banner, Requests row and favourites go before it and raise `INBOX_HEADER_ITEM_COUNT` (`model/InboxListIndexes.kt`), which `InboxListIndexes.rowRange` subtracts.
2. The filter: `InboxFilters.roomListFilter(selection, networkRooms)` (`model/InboxChips.kt`). Favourites and search must use it, and `InboxHideRules.apply` (`datasource/InboxHideRules.kt`) for hiding.
3. The row sheet: `components/InboxRowMenuSheet.kt`. Add items to `InboxRowMenuItem` and `InboxRowMenu.items()`; `InboxRowMenuContent` renders the list.
4. `RoomOrigins` (`features/networks/api`): `badges`, `networks`, `sourceOf`, `manualTagOf`, `roomsOf`, `resolve`, `setManual`, `detectAgain`. Bound per session in `SessionRoomOrigins`; implementation `origin/DefaultRoomOrigins.kt`.
5. Bridge info is read only by `HomeserverStateClient` (homeserver URL from the SDK, token per call, no redirects, 2 MiB cap). Trust rule in `origin/BridgeInfo.kt`: `passesSenderRule` (sender is the named bot, own server) when the state is read, then `trustedNetworkOf` (the bot is a registry network's bot) whenever badges are computed. Never label a room from an event whose bot the registry does not know.
6. `protocol.id` is the bridge type; `Network.bridgeType` holds whoami's `beeper_bridge_type`.
7. Test tags added: `stonechat-inbox-chips`, `stonechat-inbox-chip`, `stonechat-inbox-show-all`, `stonechat-inbox-row-menu-network`. The badge's content description is the network's name.
8. Rig fixtures: `stonechat/testrig/scripts/make_fixtures.py` (`--mode smoke` or `rig`), run by both workflows. Smoke names come in as `SMOKE_FIX_*`, `SMOKE_NETWORK_NAME`, `SMOKE_BOT_NAME`.
9. `advanceUntilIdle()` does not run background work with delays: tests of code running in `backgroundScope` advance the clock instead.
10. Three audits ran before the merge (Neon, then two Fable 5.2 audits, `antigravity/M07-audit-report-*.md` in the project files); their findings are in the two audit sections above. Nested chats get no badge from the walk (B1): never give a badge from SDK creators, which an invite from another server can forge. Texts in cached bridge info from bots the registry does not know are kept but never shown: show `protocolName` or `groupName` only from the candidate `labelOf` chose.
