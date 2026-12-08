# M08b Inbox extras: search, row actions, swipe

Status: done
Date: 2026-12-08
Branch and pull request: `m/08b-inbox-extras`, [pull request 13](https://github.com/gureetk/stonechat-android/pull/13)
Upstream base: Element X v26.11.1 (Stonechat `stonechat` at `7ca7fc17`, M8a merged)

Brief: `briefs/M08-inbox-extras.md`, Parts 5 to 8. M8a (Requests, favourites, banners) is merged.

## Result

- **Search.** The pill at the top no longer says "Chats": it is a search field (a search icon and the hint "Search"), with the avatar button at its right end as before. Tapping it replaces the list with the search: the same pill, now with a back arrow, the text field (focused, with the cursor) and a clear button. Typing finds joined chats by name (case and accents ignored), 200 ms after the last key. Results are the inbox's own chat rows, with their network badges and unread state; bridge bot rooms stay hidden and invites never show (they are in Requests). Tap opens the chat, long press opens the row's sheet. Before any query a hint line shows ("Type part of a chat's name"); a query with no match says "No chats match". Back (or the arrow) closes the search and clears the query.
- **The long-press sheet** has, in order: Mark as read or Mark as unread (Element's rule: "read" while the chat has new content), Favourite (Element's switch: "Favourite" or "Favourited"), Mute or Unmute, Network and Detect again (M7), Leave ("Leave conversation" for a direct chat, "Leave room" otherwise), as in Element's room list menu without Settings and Report. Each item but the favourite switch closes the sheet, then acts; a failure shows Element's "Sorry, an error occurred" snackbar. Leave opens Element's own confirmation dialogs (and, for the last owner of a room, Element's "choose new owners" screen first). The sheet works the same from a row, a favourite in the grid and a search result.
- **Swipe.** Dragging a chat row from start to end past 40 % of its width marks it read (when it has new content) or unread (otherwise), the same call as the sheet's item, and the row snaps back. The swipe uncovers the action's icon and "Read" or "Unread" on the accent colour. There is no swipe to the left (kept free for archive), none on search results, the grid or invites.
- **Empty states.** The filter-empty state (M7, "No chats match this filter" with "Show all") is unchanged; the search's "No chats match" is a separate string. The empty account's line stays as M5 left it (M9).

## How it was verified

CI rounds on pull request 13 (workflow `stonechat-build.yml`):

1. `29abb418` (run 48135371727): the fdroid debug APK built; the inbox unit tests did not compile (two backtick test names held ";", which Kotlin forbids on the JVM).
2. `76dddd14` (run 48136562583): APK built; inbox unit tests 91 run, 3 failed: a test still expected M7's two-item sheet, the fake room list service builds its `allRooms` list when constructed (counted as a search list), and closing the search emitted one state that was closed but still held the query (two writes; the query is now cleared first). Previews rendered and published. Smoke cancelled by the next push.
3. `132a4e38` (run 48137824228): APK built, all unit tests passed (inbox 91 of 91, networks 374 run, 5 skipped as before), previews rendered. Smoke: flows 01 to 08 passed; `09_search` failed: the fragment `setup_smoke.py` chose held a space ("l f") and Maestro's `inputText` typed it as " fl", which matches no chat. Fragments are now letters and digits only ("fh1" for the rig's first chat).

4. `005bb41d` (run 48143017946): **all green.** APK built; unit tests inbox 91 of 91 and networks 374 (5 skipped, as before); previews rendered and published; smoke: every flow passed for both users (smoker 01, 02, 03, 04, 06, 07, 08, 09, 10; invitee 01, 02, 05). `02_firstrun` met the emulator's "isn't responding" dialog on its first try and passed on the script's one retry, as in earlier milestones' runs.

5. `5765a83a` (run 48143017946, log-only change): APK, unit tests and previews green; smoke `09_search` failed again: "mws" arrived in the field as "wsm". The cause was the app, not Maestro: the field took its text from the presenter's state, which reaches the field a frame after a key, and in that frame the field put its cursor back before the first character. Round 3's " fl" was the same bug (round 4 passed by timing). The field's text now lives in a `TextFieldState` held by the presenter, as Element's own search does; the query is read from it, and `ClearQuery` replaces `UpdateQuery`.

6. `e38ee3b6` (run 48155059631): **all green.** APK built; unit tests inbox 91 of 91 (the clear button now tested too) and networks 374 (5 skipped); previews rendered; smoke: every flow passed for both users, `09_search` typing "p3b" and finding the first bridged chat. `02_firstrun` again passed on its retry after the emulator's "isn't responding" dialog.

What the smoke screen dumps of round 4 show (round 6 passed the same steps):

- `09_search`: the search opened with its hint and without the inbox list; typing "vmu" (part of the first bridged chat's name) showed the results list holding that chat and not the second bridged chat; back closed the search and the inbox list was there again with the pill.
- `10_row_actions` on the second bridged chat: the sheet opened with its read item; "Mark as unread" closed it and the sheet then offered "Mark as read"; "Mute" closed it and the row then carried "Muted"; the sheet then offered "Unmute"; the Network item opened M7's choice ("Automatic"), and back closed both.

Not verified: the swipe gesture itself (no smoke step drives it; its event is unit-tested, and its action is the sheet's, which `10_row_actions` covers); Leave on the emulator (it would remove a chat later flows use; Element's dialog and the node's wiring are unchanged Element code, the presenter's call is unit-tested); Favourite through the sheet on the emulator (unit-tested; the grid itself was smoke-tested in M8a).

Previews (Paparazzi, `previews` job, committed under `stonechat/build-log/img/M08b/`, Night only as M7 and M8a):

- `stonechat_InboxSearchView_Night_0`: results for "o" (rows with badges, a muted row); `_1`: "No chats match"; `_2`: the hint before any query.
- `stonechat_InboxRowMenuSheet_Night_3` (read chat: "Mark as unread", Favourite off, Mute, Network, Detect again, "Leave room"), `_4` (unread favourite: "Mark as read", "Favourited" on), `_5` (muted direct chat: "Unmute", "Leave conversation").
- `stonechat_SwipeToReadRow_Night_0`: the swipe's background for an unread row ("Read") and a read row ("Unread").
- `stonechat_InboxView_Night_1` (empty account, unchanged), `_2` (the search pill in the top bar), `_10` (filter empty, unchanged), `_11` (the sheet over the list).

Not verified on a phone: everything (H2).

## Changes

New files in `features/inbox/impl` (`ca.gureet.stonechat.features.inbox.impl`):

- `actions/InboxRoomActions.kt`: mark as read (Element's `DefaultMarkRoomAsRead` steps), mark as unread, favourite, mute, unmute (with the room's own encryption and direct flags).
- `actions/InboxSwipe.kt`: the swipe's event, the sheet's read item's.
- `search/`: `InboxSearchDataSource` (on `InboxSmallList`, page size 30, at most 90 rows), `InboxSearchPresenter`, `InboxSearchState` (with `InboxSearchResults` and `InboxSearchEvent`), `InboxSearchView`, `InboxSearchStateProvider`.
- `components/SwipeToReadRow.kt` (Material's `SwipeToDismissBox` and the uncovered background).
- Tests: `actions/InboxRoomActionsTest.kt`, `search/InboxSearchPresenterTest.kt`, `components/InboxRowMenuItemsTest.kt`; additions to `InboxPresenterTest` and `InboxRowFactoryTest`.

Changed:

- `InboxPresenter`, `InboxState`, `InboxEvent`: the search state, Element's leave state, the actions' events (`MarkAsRead`, `MarkAsUnread`, `SetFavourite`, `SetMuted`, `LeaveRoom`). `InboxRowMenu` carries `hasNewContent`, `isFavorite`, `isMuted`, `isDm`, taken from the chat's row (main list, grid or search results) on every change.
- `InboxView`: the search replaces the list while open; chat rows are wrapped in the swipe; Element's leave dialogs drawn from the node.
- `InboxFlowNode`: Element's `LeaveRoomRenderer` and the "choose new owners" step (`ChangeRoomMemberRolesEntryPoint`), as in `HomeFlowNode`.
- `components/InboxTopBar.kt`: the search field in the pill (`InboxPill` is shared with the search).
- `components/InboxRowMenuSheet.kt`: the new items, their events (`eventFor`), three new preview states.
- `model/InboxRow.kt`, `datasource/InboxRowFactory.kt`: `hasNewContent` (Element's rule, already in `InboxUnreadRules`).
- `build.gradle.kts`: `features.leaveroom.api`, `features.rolesandpermissions.api`, `libraries.preferences.api` (Element modules, no new external dependency); tests: `libraries.preferences.test`, `libraries.push.test`.
- Strings `stonechat_inbox_menu_mark_unread`, `stonechat_inbox_search_hint`, `stonechat_inbox_search_empty`, `stonechat_inbox_swipe_read`, `stonechat_inbox_swipe_unread`. Element's common strings for the rest ("Search", "Mark as read", "Favourite", "Mute", "Leave room").
- Test tags `stonechat-inbox-search`, `-search-field`, `-search-results`, `-search-hint`, `-search-empty`, `stonechat-inbox-row-menu-read`, `-favourite`, `-mute`, `-leave`.
- Smoke: `02_firstrun`, `03_home` and `05_invitee_auto_join` wait for the pill instead of "Chats"; new `09_search` and `10_row_actions`; `setup_smoke.py` writes `SMOKE_SEARCH_FRAGMENT`; `run_on_emulator.sh` runs the two new flows; README table updated.

Element files edited: none. The ledger in `UPSTREAM.md` is unchanged.

## Decisions

1. **A blank query shows a hint line**, not recent chats (the brief left the choice open): the inbox's own list is right behind the search, and a hint costs no fourth list while nothing is typed. The search's list filters on `RoomListFilter.None` until there is a query.
2. **The search replaces the list rather than covering it.** Drawn over the list, the hidden rows would stay in the accessibility tree and in the smoke test's screen dumps (so `09_search` could not prove a chat absent). The list's scroll position is kept: its state lives above the switch.
3. **The pill holds a search icon and the hint; the text field itself lives in the open search**, in the same pill at the same place. A text field in the closed pill would pop the keyboard over the inbox on any stray tap.
4. **The search's list exists only while the search is open** (created in the presenter's composition, ended with it), so a real account runs at most four lists only while searching.
5. **Search results are capped at 90** (three pages of 30, loaded as pages fill). A name search that matches more needs more letters. Results' networks are asked for (`RoomOrigins.resolve`), the first 30, as the inbox does for its visible rows; results do not subscribe to room updates the way the inbox's visible rows do.
6. **The favourite item keeps the sheet open**, as Element's switch does; every other item closes it first (the brief's "each action closes the sheet first" is followed for the others).
7. **Unmute reads the room's encryption and direct flags from the room's info at the moment of the call** (`RoomDetailsPresenter` does the same with `room.isDm()`), not from the row.
8. **Leave reuses Element's whole leave flow**, including the last-owner case: `InboxFlowNode` pushes Element's "choose new owners" screen and leaves without asking again after it, exactly as `HomeFlowNode` does. Leave's label follows the room ("Leave conversation" for a direct chat).
9. **Swipe threshold 40 % of the row** (Material's default is 25 %), so a slanted vertical scroll does not toggle a chat; the swipe's `onDismiss` lambda is remembered, because Material restarts its effect when the lambda changes and would otherwise run the action twice while the row has not yet snapped back. Material 1.5.0-rc01's non-deprecated API (`onDismiss`, no `confirmValueChange`).
10. **Smoke waits on the text "Search"** where a flow must wait for either the inbox or a "isn't responding" dialog (`02`, `03`, `05`): Maestro's `visible` takes one text pattern or one id, not both, and the "Wait" handling needs the text. The flows then assert the tag `stonechat-inbox-search`.
11. **`10_row_actions` proves the actions through the sheet itself**: after "Mark as unread" the sheet offers "Mark as read", after "Mute" it offers "Unmute" and the row carries "Muted". The highlight is a colour and does not show in a screen dump.
12. **The search field's text is a `TextFieldState` owned by the presenter** (Element's `RoomListSearchPresenter` and `GlobalSearchPresenter` do the same), not a string sent back through events: see CI round 5.

## What leaving a bridged chat does on the bridge

Read in mautrix-go (`bridgev2/portal.go`, `handleMatrixMembership`) and mautrix-whatsapp (`pkg/connector/handlematrix.go`, `HandleMatrixMembership`), main branches, 2026-12-08:

- bridgev2 drops a user's own leave unless the bridge's config sets `bridge.bridge_matrix_leave: true`. **The default is `false`** (`bridgev2/matrix/mxmain/example-config.yaml`: "Should leaving Matrix rooms be bridged as leaving groups on the remote network?"). With the default, leaving only takes the room out of the user's portal cache: nothing happens on WhatsApp, and the chat comes back as an invite at the next message (which M4 relies on and never accepts again).
- With `bridge_matrix_leave: true`, the network connector's `HandleMatrixMembership` runs. mautrix-whatsapp then removes the user from the WhatsApp group (`UpdateGroupParticipants` with "remove" on the user's own JID, which is leaving the group), unfollows a channel (newsletter), and does nothing for a direct chat.
- The test rig's bridge does not set the option.

## Problems and open questions for the Director

- **Leaving a bridged group can leave the real group** on a server whose bridge sets `bridge_matrix_leave: true`. Element's dialog does not say so. The owner's server config decides; if it is on, the dialog should warn (a later milestone; Element's dialog is unchanged here, as the brief says).
- Search results do not subscribe to their rooms' updates (`subscribeToVisibleRooms`) as the inbox's visible rows do, so a result's preview may be a little stale while the search is open. The results do follow the room list's own updates.
- The swipe's start edge meets the system back gesture on phones with gesture navigation: a swipe that starts at the very edge is taken by the system. Check on H2.

## For the next hand test

Added to H2's list (after M7's and M8a's):

1. Tap the pill: the search opens with the keyboard; type part of a chat's name: matching chats show with their badges; back closes it and the list is where it was.
2. Long press a chat: Mark as read or unread, Favourite (the switch, and the grid follows), Mute (the row shows the muted mark) and Unmute, Network, Leave (Element's dialog).
3. Swipe a chat from left to right: it turns unread (or read), and the row snaps back. A short drag or a vertical scroll does nothing.
4. Leave a bridged chat: what happens in WhatsApp (or the bridged app) depends on the server's `bridge_matrix_leave`; note it.

## Handoff

1. Search: `search/` holds `InboxSearchPresenter` (presented by `InboxPresenter`, state at `InboxState.search`, the field's text in `queryState`), `InboxSearchDataSource` (an `InboxSmallList`, created only while the search is open) and `InboxSearchView` (drawn by `InboxView` in place of the list while `search.isActive`). The filter is `InboxSearchDataSource.filterFor(query)`: `Joined` and `NormalizedMatchRoomName`, `None` while blank.
2. Row actions: `actions/InboxRoomActions` (read, unread, favourite, mute, unmute) and `InboxEvent.MarkAsRead`, `MarkAsUnread`, `SetFavourite`, `SetMuted`, `LeaveRoom`. `InboxPresenter.runAction` logs a failure and shows Element's generic error snackbar.
3. The sheet's items come from `InboxRowMenu.items()` in `components/InboxRowMenuSheet.kt`, its events from `eventFor(item)`. `InboxRowMenu` takes its flags from the row in the main list, the grid or the search results.
4. Leave is Element's whole flow: `leaveRoomPresenter` in `InboxPresenter`, `LeaveRoomRenderer` drawn through `InboxView`'s `leaveRoomView` slot, and the "choose new owners" step in `InboxFlowNode` (copied from `HomeFlowNode`).
5. `InboxRow.hasNewContent` is Element's read/unread rule; the swipe (`components/SwipeToReadRow.kt`, `actions/InboxSwipe.kt`) and the sheet's first item both use it.
6. The empty account's state (`InboxView_Night_1`, "No chats yet") and the filter-empty state are still M5's and M7's: M9's empty state can add a header item through `InboxHeader.items` as M8a's handoff says.
7. Test tags added: `stonechat-inbox-search` (the pill's field, now also what flows wait on instead of "Chats"), `-search-field`, `-search-results`, `-search-hint`, `-search-empty`, `stonechat-inbox-row-menu-read`, `-favourite`, `-mute`, `-leave`.
8. Smoke: `SMOKE_SEARCH_FRAGMENT` (letters and digits only: Maestro's `inputText` mangles spaces). `10_row_actions` leaves the second bridged chat unread and muted; flows after it must not expect that chat read or unmuted.
9. A flow that waits for "the inbox or an ANR dialog" waits on the text "Search" (one text pattern), then asserts `id: stonechat-inbox-search`.
10. Open for the Director: leaving a bridged group leaves the real group only where the bridge sets `bridge_matrix_leave: true` (default false); Element's dialog does not warn.

