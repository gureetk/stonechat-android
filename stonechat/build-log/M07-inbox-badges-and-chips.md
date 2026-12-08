# M07 Inbox badges and chips

Status: done, fixes pending (the owner's external audit found 2 blockers and 11 should-fixes; not merged)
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
2. **The bridge space tree.** M3's registry now also walks spaces inside a login's bridge space when the network's bot created them, to four levels (a WhatsApp community, a Discord guild and its categories). A room found there is badged only when the bot created it too.
3. **The room's bridge info** (`m.bridge`, or the legacy `uk.half-shot.bridge`), read over HTTP from the user's own homeserver with the user's token, for rooms on screen and the next 20, two at a time. Accepted only when the event's sender is its `bridgebot`, that bot is on the user's own server, and `protocol.id` is set. Answers are cached (`stonechat-origins.json` in the cache folder): found for 90 days, none for 30, not readable for 1.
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

Not verified: anything on a real phone or a real WhatsApp bridge. The badge icon at 18 dp is only seen in previews, with Element's sample image standing in for a bridge icon.

## Changes

New in `features/networks`:

- `api/.../RoomOrigins.kt`: `RoomOrigins`, `OriginSource`, `ManualTag`.
- `impl/.../origin/BridgeInfo.kt` (parser, trust rule, choice, text cleaning), `HomeserverStateClient.kt`, `OriginStore.kt`, `ManualTagStore.kt`, `DefaultRoomOrigins.kt`.
- `impl/.../di/SessionRoomOrigins.kt` (binding in the session scope).
- `test/.../FakeRoomOrigins.kt`.
- Changed: `BridgeRoomGateway` (`creators`, `isSpace`), `SdkBridgeRoomGateway`, `DefaultBridgeRegistry` (nested walk, nested accept), `BridgeRegistryStore` (nested index, file version still 1), `BridgeRegistryFactory` and `NetworksSession` (create the origins).
- Tests: `DefaultBridgeRegistryNestedTest` (13), `BridgeInfoTest`, `OriginStoreTest`, `HomeserverStateClientTest`, `DefaultRoomOriginsTest`, one more `NetworksStartupTest` case, and the rig test (`BridgeRigTest`, extended).

New in `features/inbox`:

- `components/NetworkBadge.kt`, `components/InboxChipsRow.kt`, `components/InboxRowMenuSheet.kt`, `datasource/InboxHideRules.kt`, `model/InboxChips.kt` (chips, `InboxFilters`), `model/InboxListIndexes.kt` (`INBOX_HEADER_ITEM_COUNT`).
- Changed: `InboxView` (sticky chips, filter-empty line, sheet, own visible-range effect), `InboxPresenter`, `InboxState`, `InboxEvent`, `InboxDataSource` (badge and hide step after the row cache, `updateFilter`, resolve), `InboxRow`, `InboxRowFactory`, `InboxRows` (badge, long press), strings, test tags, previews.
- Tests: `InboxHideRulesTest`, `InboxModelTest`, `NetworkChoicesTest`, and new cases in `InboxDataSourceTest` and `InboxPresenterTest`.

Rig and smoke:

- `stonechat/testrig/scripts/make_fixtures.py` (new). **The fixtures are hand-made**: their shapes are copied from mautrix-go's bridge info and the Discord rewrite's layout, not produced by a real bridge.
- `stonechat/smoke/flows/07_chips.yaml`, `flows/lib/to_top.yaml`, `flows/lib/nowhere_in_list.yaml` (new); `03_home`, `04_open_chat`, `05_invitee_auto_join`, `run_on_emulator.sh` and the smoke README changed.
- Workflows: `stonechat-build.yml` (the smoke job makes the fixtures), `stonechat-networks-rig.yml` (the rig job makes them).

Element files edited: none.

## Decisions

- **Split**: not split into M7a and M7b; everything fit in four CI rounds.
- **Chip colours** (no hex): selected `bgActionPrimaryRest` with `textOnSolidPrimary` in medium weight; others `bgSubtleSecondary` with `textPrimary` (no text token has the mockup's #D0D0D3). Badge ring `bgCanvasDefault`; letter badge fill `borderInteractiveSecondary` (#48484C at Night) with `textPrimary`, 10 sp medium.
- **Sticky header**: the chips are a `stickyHeader` item (key `stonechat-chips`). The list's top padding moved from `contentPadding` to the list's own padding, so the pinned chips stop under the top bar. Element's `OnVisibleRangeChangeEffect` takes the first visible item and the count, which goes wrong with a pinned header, so the inbox has its own effect that maps the visible indexes to row indexes (`InboxListIndexes.rowRange`, unit-tested). M5's scroll fix (`requestScrollToItem(0)` at the top) is unchanged: item 0 is now the chips, so the list stays at the top with the chips and the newest chat.
- **The filter is not touched until a chip is first used**, so M5's list keeps its original filter. After that, All sends an empty `RoomListFilter.all()`.
- **Empty state**: with any chip on, an empty list is the filter's ("No chats match this filter"), never M5's "No chats yet".
- **Spaces get no badge** and are not in `roomsOf`, and neither is a room in a login space's list whose creators are known and do not include the network's bot (round 3 showed an outsider's space claiming the bridge space as its parent got M3's badge). Unknown creators keep M3's badge, so nothing changes for a chat whose info has not loaded.
- **Bridge type**: the registry keeps whoami's `beeper_bridge_type` (`Network.bridgeType`, saved as `bridge_type`) and the bridge info's `protocol.id` matches either it or `network_id` (Part 0.2 found they differ on the rig).
- **Registry file**: version stays 1; new keys `nested_rooms`, `nested_spaces`, `not_badged`, `bridge_type` default to empty, so a file from M3 to M6 loads (tested).
- **Nested accept**: a joined nested space counts in `spacesJoined`, not `invitesAccepted`. Children of a community the user is not in count as `chatsWaitingForInvite`; M4's starter still stops after its six timed retries (`StartupConfig.retryDelaysMs`), tested with 5,000 such chats.
- **Hide rule for invites**: an invite is hidden when the inviter is a bridge bot, the room is not a space, every known hero is a bot, and the room has no name of its own or the bot's name. This does not rely on `isDirect` on invites, and leaves named bot invites (M4's declined and left chats) alone.
- **Row sheet**: `InboxRowMenuContent` takes a list of `InboxRowMenuItem`s (Network, Detect again) so M8 can add items. "Detect again" shows for a chat with a badge or a tag (also for a tree badge, where it only clears a tag; harmless).
- **`RoomOrigins.manualTagOf`** was added beyond the brief's interface, for the sheet's current choice.
- **Fixtures**: the bot is whoami's `bridge_bot`, posed as with the appservice token and `user_id` (mautrix's `sender_localpart` is random). The masquerade worked, so items 1 to 3 carry the "bot made it" proof. The fixtures copy the bridge's real `protocol` object. The spoof claims WhatsApp (`protocol.id` `whatsapp`), so a broken trust rule would show a "WhatsApp" chip, which 03_home checks is absent.
- **Smoke flows** find rows with `scrollUntilVisible` (the fixtures push the bridged chats down) and check absence on five screens (`flows/lib/nowhere_in_list.yaml`).
- **Test failures in the log**: `junit_summary.py --failures` prints the first lines of each failure, because builders cannot download the reports.
- **Size**: about 2,400 lines of production code against the brief's 1,800, mostly the origins (stores, client, worker) and the inbox composables.

## Problems and open questions for the Director

1. **Hidden-invite risk**: an unnamed direct-chat invite from a bot with no heroes yet would be hidden. bridgev2 names direct portals after the contact, so this should not happen, but check on H2 that a new WhatsApp direct chat invite shows.
2. **Index shift**: `roomList.updateVisibleRange` gets the visible range in rows after hiding; the SDK's list still has the hidden rooms. The shift is the number of hidden rooms above the range (a handful), so paging starts a little early or late. Harmless at a 60-room threshold.
3. **Rig badges show letters**: the rig bridge's icon is an `mxc://` URL the emulator could load through Tuwunel, but the dumps cannot show an image. The icon path is only checked in previews and on H2.
4. **The Unread chip** uses the SDK's `RoomListFilter.Unread`. A muted room with messages shows in it although M5's row does not highlight it; not changed.
5. **Not done (stretch)**: the background pass that resolves rooms outside the visible range. A network known only by bridge info lists the rooms resolved so far; on the rig every room fitted in the visible range plus 20, so nothing was left unresolved (the app's log: 5 requests for 5 candidate rooms).
6. **Discord**: no bridgev2 Discord release exists; nothing was run against it. When one does, check what `network` holds, whether the guild space hangs under the personal space, and how many requests a big server causes.
7. **The admin room on Tuwunel** is a normal room and stays (decision 6 of the brief).

## For the next hand test

On a phone with a real account (H2), in order:

1. Open the inbox. WhatsApp chats show a small WhatsApp badge at the avatar's bottom right; the icon is readable at 18 dp and the dark ring separates it from the avatar. Plain Matrix chats have none.
2. The WhatsApp bridge's management room and the bot's direct chat are gone from the list.
3. In a WhatsApp community: its chats show the badge. To check that it came from the community walk, tap the WhatsApp chip: the community's chats stay in the list.
4. Tap "Unread", then the WhatsApp chip: only unread WhatsApp chats. Tap "All": everything is back.
5. Long-press a chat whose badge is wrong or missing: the sheet shows "Network" and its source. Choose WhatsApp: the badge appears, and the sheet now says "Set by you". Choose Automatic: it goes back to what was detected.
6. Leave a bridged chat: it does not come back after a restart.
7. A new direct chat on WhatsApp: its invite (or the chat, if already accepted) shows in the list.

## Handoff

1. Header items: the chips are a `stickyHeader` in `InboxView.RowList`. M8's banner, Requests row and favourites go before it and raise `INBOX_HEADER_ITEM_COUNT` (`model/InboxListIndexes.kt`), which `InboxListIndexes.rowRange` subtracts.
2. The filter: `InboxFilters.roomListFilter(selection, networkRooms)` (`model/InboxChips.kt`). Favourites and search must use it, and `InboxHideRules.apply` (`datasource/InboxHideRules.kt`) for hiding.
3. The row sheet: `components/InboxRowMenuSheet.kt`. Add items to `InboxRowMenuItem` and `InboxRowMenu.items()`; `InboxRowMenuContent` renders the list.
4. `RoomOrigins` (`features/networks/api`): `badges`, `networks`, `sourceOf`, `manualTagOf`, `roomsOf`, `resolve`, `setManual`, `detectAgain`. Bound per session in `SessionRoomOrigins`; implementation `origin/DefaultRoomOrigins.kt`.
5. Bridge info is read only by `HomeserverStateClient` (homeserver URL from the SDK, token per call, no redirects, 2 MiB cap). Trust rule in `origin/BridgeInfo.kt`.
6. `protocol.id` is the bridge type; `Network.bridgeType` holds whoami's `beeper_bridge_type`.
7. Test tags added: `stonechat-inbox-chips`, `stonechat-inbox-chip`, `stonechat-inbox-show-all`, `stonechat-inbox-row-menu-network`. The badge's content description is the network's name.
8. Rig fixtures: `stonechat/testrig/scripts/make_fixtures.py` (`--mode smoke` or `rig`), run by both workflows. Smoke names come in as `SMOKE_FIX_*`, `SMOKE_NETWORK_NAME`, `SMOKE_BOT_NAME`.
9. `advanceUntilIdle()` does not run background work with delays: tests of code running in `backgroundScope` advance the clock instead.
10. Pull request 11 must not merge yet. The owner's audit (Gemini, "Neon") is in the project files at `antigravity/M07-audit-report-neon.md` (prompt: `antigravity/M07-audit-prompt.md`). Its blockers: finding 12, a local user who is not the bot can name themself as `bridgebot` and get a known network's badge or a new chip (`isTrustedBridgeInfo` and `combineOrigins` do not tie the bot to a registry network); finding 15, `computeNested` accepts a room whose `creators` merely contain the bot, which room version 12's `additional_creators` lets anyone claim (fix: creators must be exactly the bot). This chat was compacted, so per RULES 8 a fresh chat does the fixes on this branch. The report's summary calls the blockers "10 and 13"; the numbered list has them as 12 and 15.
