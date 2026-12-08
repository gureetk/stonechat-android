# M08a Inbox extras: Requests, favourites, banners

Status: done
Date: 2026-12-08
Branch and pull request: `m/08a-inbox-extras`, [pull request 12](https://github.com/gureetk/stonechat-android/pull/12)
Upstream base: Element X v26.11.1 (Stonechat `stonechat` at `ab6be207`, M7 merged)

Brief: `briefs/M08-inbox-extras.md`, Parts 1 to 4. M8b (search, the long-press actions, swipe, empty states) is a later chat.

## Result

- The inbox's main list shows **joined chats only**. Invites, space invites included, are no longer rows: a **Requests row** at the top of the list (56 dp: an icon where the chats have their avatar, "Requests", an accent dot while any invite is unseen, the count, a chevron) shows while there are invites, and opens the **Requests screen**: a top bar with back, M5's invite rows (Accept and Decline), Element's shared accept and decline view with its decline confirmation, and "No requests" when the last one goes. Opening the screen marks the invites shown as seen (Element's `SeenInvitesStore`), which clears the dot. Accepting opens the room. Invites hidden by M7's rule (a bridge bot's invite to a room with only the bot) are neither listed nor counted.
- A **favourites grid** sits above the chips: up to eight favourites, four per row, 60 dp avatars, the unread dot (10 dp, 2 dp ring) at the top right while the chat is highlighted, M7's network badge at the bottom right, a 12 sp label (medium and bright when unread). It follows the chips (Unread shows unread favourites only, a network only its favourites) and disappears when there is nothing to show. Favourites stay in the main list as well. Tap opens the chat, long press opens the row's sheet.
- **One banner** at a time, first in the list: "Waiting for network" while the sync service is offline (no button, cannot be dismissed, the cached list stays usable), then confirm the recovery key, set up recovery, the full-screen-intent permission (calls), battery optimisation. Recovery buttons open Element's recovery screens; the permission buttons go to Element's presenters. A dismissed security banner returns after a restart, as in Element.
- The banner, the Requests row and the grid scroll away with the list; the chips stay pinned under the top bar (M7's sticky header).

## How it was verified

GitHub Actions, workflow "Stonechat build", pull request 12. Final green run: 48122764165 on `37fe87cd` (every job green: build, unit tests, previews, publish-previews, emulator smoke for both users).

- Rounds: 1 (`e616b586`): build, unit tests and previews green; smoke passed `01` to `06` and failed in `07_chips`: a selector with the chip's tag and text on one node found nothing (the chip's node has the tag, its text is a node below it). 2 (`7da05100`): `containsChild` did not match either. 3 (`79c19ee4`, cancelled by the next push) and 4 (`37fe87cd`): `containsDescendants`, all green.
- **fdroid debug build**: green.
- **Unit tests of `features/inbox/impl`**: 68 tests, 0 failed (`InboxPresenterTest` 16, `InboxDataSourceTest` 12, `InboxRowFactoryTest` 13, `InboxHideRulesTest` 7, `InboxSmallListsTest` 6, `InboxModelTest` 6, `InboxBannersTest` 3, `NetworkChoicesTest` 3, `RequestsPresenterTest` 2). The networks module's tests ran too, unchanged and green.
  - Banners: `InboxBannersTest` checks the priority for every combination of the five inputs (2 × 5 recovery states × 2 × 2 × 2 = 80 cases), that only offline cannot be dismissed, and Element's recovery states that show nothing. `InboxPresenterTest` reaches each banner from the presenter: offline (and its dismissal doing nothing, and clearing when back online), set up recovery and confirm the key (and dismissal lasting), full-screen intent and battery (their action and dismiss events, in priority order).
  - Requests: the data source's filter, page size and paging, the bot-invite hide rule and joined rooms left out; the row's count and unseen dot and its going with the last invite; the screen marking shown invites seen; accept and decline (with confirmation, no block).
  - Favourites: filter, page size 8, order, the cap, badges, hide rules, never paging; the header items as the grid appears; a favourite's sheet named from the grid.
  - Header items and row ranges with 1 to 4 header items; the composed filters.
- **Emulator smoke test** (run 48122764165), from the screen dumps in the log:
  - `03_home` (smoker): the list's top is the "Set up recovery" banner (the rig user has no recovery: Element's rule), then the Requests row with the unseen dot and count `1` (the invite from `asker`), then the favourites grid with one cell (the tagged bridged chat, with the network's letter badge), then the chips and the rows.
  - `07_chips` passed with the grid above the chips.
  - `08_requests` (smoker): the Requests screen listed the invite; Decline showed Element's "Decline invite" dialog; confirming removed it; back on the inbox the Requests row is gone (the dump after the flow has banner, grid, chips, rows, and no `stonechat-inbox-requests`). The bot's direct-room invite from the fixtures did not show in Requests (hidden by M7's rule or accepted by the app).
  - `05_invitee_auto_join` (invitee): the bridged chat appeared as a row and the Requests row went; the final dump has the banner, the chips and the accepted chats, no Requests row. Whether the row was caught while the invites were still pending (screenshot `050b`) is not in the log; it is in the `stonechat-smoke` artifact.
- **Rows above the fold with the whole header** (the brief's question): on the preview's 1080 by 1920 screen (Nexus 5, 360 × 640 dp, the emulator's size), the offline banner, Requests, eight favourites (two rows) and the chips leave **one full chat row and the top of a second** (`stonechat_InboxView_Night_12.png`). The actionable banners are taller (a button), so with one of those and a full grid no full row shows. With four favourites (one grid row) and no banner, five rows show (`_13`). The smoke test does not measure positions.
- **Previews** rendered by Paparazzi in the `previews` job and committed under `stonechat/build-log/img/M08a/` (Night only, as M7):
  - `stonechat_RequestsRow_Night_0.png`: the row with the unseen dot and count 3, then without the dot.
  - `stonechat_RequestsView_Night_0.png` (three invites: direct chat, group, space), `_1` ("No requests"), `_2` (loading).
  - `stonechat_FavouritesGrid_Night_0.png` (one), `_1` (four), `_2` (eight, two unread with the dot, badges with an icon and a letter, a long name).
  - `stonechat_InboxBannerView_Night_0.png` to `_4`: offline, confirm the recovery key, set up recovery, full-screen intent, battery.
  - `stonechat_InboxView_Night_12.png` (the whole header over the rows), `_13` (Requests seen and four favourites), `_14` (offline banner over the skeleton), `_3` (M5's rare rows, now without the two invite rows).

Not verified:

- Anything on a phone (H2). The offline banner on a device: the smoke emulator is always online; the banner is covered by the unit test and a preview only.
- The networks rig workflow did not run for this pull request (its path filter does not cover the inbox); nothing in `features/networks` changed.
- A space invite in Requests on the rig: the invitee's bridge space invite is accepted by the app within seconds, and the flow does not catch the row reliably. The data source keeps space invites (the SDK's base filter lets them through) and the unit test's preview shows one; a joined space is not in the main list (`Joined` plus the SDK's non-space base filter).
- Time to first row with three lists running (main, favourites, requests): not measured on the emulator beyond the flows passing in their usual times. Flag for H2.

## Changes

New files in `features/inbox/impl` (`ca.gureet.stonechat.features.inbox.impl`):

- `datasource/InboxSmallList.kt`: a small room list of its own, mapped by `InboxRowFactory` and `InboxHideRules`, with a check on each row in case a first page arrives before the list's filter.
- `datasource/InboxRequestsDataSource.kt`: invites (`RoomListFilter.Invite`, page size 20, pages until a page is not full, at most 200).
- `datasource/InboxFavouritesDataSource.kt`: favourites (filter from the presenter, one page of 8, never pages).
- `model/InboxBanner.kt`: the banners and `InboxBanners.pick` (the priority, Element's recovery rule).
- `components/RequestsRow.kt`, `components/FavouritesGrid.kt`, `components/InboxBannerView.kt`, each with previews.
- `requests/`: `RequestsNode`, `RequestsPresenter`, `RequestsState` (and `RequestsEvent`), `RequestsView`, `RequestsStateProvider`.
- Tests: `datasource/InboxSmallListsTest.kt`, `model/InboxBannersTest.kt`, `requests/RequestsPresenterTest.kt`.

Changed:

- `InboxPresenter`, `InboxState`, `InboxEvent`, `InboxView`, `InboxFlowNode`, `InboxStateProvider`: the three header items, the banner state and events, the Requests navigation target. The inbox no longer holds the accept and decline state (it moved to the Requests screen).
- `model/InboxChips.kt`: `InboxFilters.mainListFilter` and `favouritesFilter`. `model/InboxListIndexes.kt`: `INBOX_HEADER_ITEM_COUNT` is gone; `InboxHeader.items` gives the header items present and `rowRange` takes their count.
- `datasource/InboxDataSource.kt`: drops invite and knocked rows (the filter does it too). `InboxRow.isFavorite`, set by the factory.
- `build.gradle.kts`: `libraries.fullscreenintent.api` and `libraries.push.api` (Element modules, for the two permission presenters; no new external dependency).
- Strings `stonechat_inbox_requests*` and `stonechat_inbox_banner_*`. Test tags in `StonechatInboxTestTag`.
- Smoke: `setup_smoke.py` tags the first bridged chat `m.favourite` for `smoker` and registers a rig user `asker` who invites `smoker` to "Smoke request"; `03_home` checks the Requests row and the grid; `05_invitee_auto_join` waits for the Requests row to go instead of "Accept"; new `08_requests`; `07_chips` taps chips by tag and text. README table updated.
- `.github/workflows/stonechat-build.yml`: `publish-previews` accepts a letter after the milestone number (`m/08a-…` publishes to `ci-previews/M08a`).

Element files edited: none. The ledger in `UPSTREAM.md` is unchanged.

## Decisions

1. **Recovery banners navigate from the view, not through presenter events.** The brief named events `OpenSetUpRecovery` and `OpenConfirmRecoveryKey`; navigation in this module is done by the node's callbacks (as Settings and New chat are), so the view calls `navigateToSetUpRecovery` and `navigateToEnterRecoveryKey` directly. The permission banners do go through events (`BannerAction`, `DismissBanner`), because their presenters own what happens.
2. **The banner also shows over the skeleton and the empty account.** Offline at the first start leaves the list loading; without this the banner would never be seen then.
3. **Requests pages until done** (up to 200 invites) so the row's count is exact; a page that is not full is the end. Brief said page size 20, which is kept as the page size.
4. **Every small list checks its rows on the device too** (invites only; joined favourites only), and so does the main list (no invite or knocked rows), because Rust's list controller applies a filter set before it exists only when it is created, and a first page could otherwise flash wrong rows.
5. **The main list's filter is set from the start**, not only once a chip is used (M7 left the SDK's default until then), since it must hold `Joined` always.
6. **The Requests row has an icon in the avatar column** (Compound's `UserAdd` in a 40 dp circle) so "Requests" lines up with the chats' names. Not drawn on the canvas; the Director compares the previews.
7. **The favourites grid keeps four slots per row**, so with one to three favourites they sit at the left, in their columns, not spread across the width. Cells are 76 dp wide (labels need more than 60 dp); the grid's side padding makes the outer avatars line up with the 16 dp margin.
8. **Banner wording is Stonechat's own** (`stonechat_inbox_banner_*`), close to Element's meaning. The confirm-recovery and full-screen banners use Element's common "Continue" for their button.
9. **Space invites go to Requests** (the brief expects this) and the main list's `Joined` filter keeps joined spaces out (the SDK's base filter already does).
10. **Knocked rooms leave the inbox.** Stonechat has no knock flow, so nothing reaches them; a room the user asked to join comes back as a chat once accepted.
11. **`07_chips` taps chips by tag and text**: the grid's badges carry the network's name as their description, which a tap by text alone could hit.

## Problems and open questions for the Director

- A favourite that the hide rules drop (a bridge bot room someone tagged as favourite) leaves a gap: the grid shows the other seven, not an eighth from further down. Rare; not handled.
- After accepting an invite from the Requests screen, back from the room returns to Requests (possibly empty), not the inbox. Element's own Requests-like flows do the same; say if it should pop.

## For the next hand test

Added to H2's list (after M7's):

1. With an invite from a real person: the Requests row shows at the top with the dot and the count; open it, the dot clears; accept one (it opens), decline another (it asks first).
2. Tag two or three chats as favourites in another client: the grid shows them above the chips; the Unread chip and a network chip narrow it; tap opens, long press opens the sheet.
3. The account's real recovery state: if recovery is not set up or the key is out of sync, the banner says so and its button opens Element's screen; close it, and it stays closed until the app restarts.
4. Airplane mode: "Waiting for network" at the top; the list still scrolls and opens cached chats; it goes when the network is back.

## Handoff

1. Header items: `InboxHeader.items(hasBanner, hasRequests, hasFavourites)` in `model/InboxListIndexes.kt` gives BANNER, REQUESTS, FAVOURITES, CHIPS (chips always, last, sticky). `InboxState.headerItems` is the list for the current state; `InboxView.RowList` emits the items in that order and `OnVisibleRowsChangeEffect` subtracts their count. `INBOX_HEADER_ITEM_COUNT` is gone. M9's empty state can add an item the same way.
2. The filter composition: `InboxFilters.mainListFilter(selection, networkRooms)` (Joined plus the chips) and `InboxFilters.favouritesFilter` (Joined, Favorite plus the chips), both on `InboxFilters.roomListFilter` (M7). The presenter's `applyFilters` sets both whenever the chips or a network's rooms change. Search (M8b) should compose `NormalizedMatchRoomName` with `Joined` the same way.
3. Data sources: `InboxDataSource` (main, paged, row cache), `InboxRequestsDataSource` and `InboxFavouritesDataSource`, both on `InboxSmallList` (factory plus `InboxHideRules`, rows rebuilt on each change, a `keep` check per row). All three are launched by `InboxPresenter`, which lives as long as the inbox flow; the Requests screen only reads `InboxRequestsDataSource.rows`. A search data source can use `InboxSmallList` with `pageAll`.
4. Banner state: `InboxState.banner: InboxBanner?`, from `InboxBanners.pick(isOnline, recoveryState, securityBannerDismissed, fullScreen, battery)`. Events `DismissBanner(banner)` and `BannerAction(banner)`; the recovery buttons call the node's `navigateToSetUpRecovery` and `navigateToEnterRecoveryKey`.
5. Requests: `requests/` (node, presenter, view). The flow pushes `InboxFlowNode.NavTarget.Requests`; accepting opens the room through `HomeEntryPoint.Callback.navigateToRoom(roomId, null, null)`. The inbox no longer has accept or decline events or state.
6. The favourites grid's long press sends `InboxEvent.ShowRowMenu`; the sheet's name falls back to the grid's row when the room is not in the main list's loaded rows. M8b's sheet items work for grid cells unchanged.
7. Test tags added: `stonechat-inbox-banner`, `stonechat-inbox-requests`, `stonechat-inbox-requests-unseen`, `stonechat-inbox-favourites`, `stonechat-inbox-favourite`, `stonechat-requests-list`, `stonechat-requests-empty`.
8. Smoke: `SMOKE_FAVOURITE_CHAT` (the first bridged chat, tagged `m.favourite`) and `SMOKE_REQUEST_CHAT` ("Smoke request", from rig user `asker`). The grid repeats chat names and the badges' network names: tap chips by `id: stonechat-inbox-chip` with `containsDescendants` (the chip's text is not on the tagged node), and expect a chat's name twice when it is a favourite.
9. The rig user has no recovery, so every smoke screen of the inbox starts with the tall "Set up recovery" banner. Flows that need more rows on screen can tap its close button (`desc='Close'`); it stays closed until the app restarts.
10. `publish-previews` now accepts branch names like `m/08b-…` (images to `ci-previews/M08b`).
