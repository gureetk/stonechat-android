# M08a Inbox extras: Requests, favourites, banners

Status: in progress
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

In progress.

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

In progress.
