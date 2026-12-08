# M05 Inbox skeleton

Status: done (merge waits for the owner's permission)
Date: 2026-12-08
Branch and pull request: `m/05-inbox-skeleton`, [pull request 10](https://github.com/gureetk/stonechat-android/pull/10)
Upstream base: Element X v26.11.1, `stonechat` at `2ff6933` (M4 `eabf917`, M6 `2ff6933`)

## Result

After sign-in the user now lands on Stonechat's own inbox instead of Element's home screen. It is one flat list of chats, newest first, under a pill that reads "Chats" with the user's avatar at its right end. Tapping a row opens the chat, and back returns to the list. The avatar opens Settings. The coral "New chat" button at the bottom right opens Element's create-room screen, and shrinks to its icon while the list scrolls down. Unread chats show a brighter preview, a coral time and a count badge. Muted chats show a bell-off icon. Invites are rows with Accept and Decline. While the first page loads, the screen shows 12 placeholder rows. An empty account shows "No chats yet".

Nothing is hidden yet: bridge rooms, bot rooms and the server's admin room all show as ordinary chats (M7 hides them).

The old home screen is not reachable by any path. Its only entry was the `homeEntryPoint` parameter of `LoggedInFlowNode`, which now takes `InboxEntryPoint`. `features/home` stays in the build, unused, as the brief asked.

M6 was merged first, so the previews render in graphite and coral.

## How it was verified

CI rounds on pull request 10:

- **Round 1, `f94d7bf6`**: the APK built. The previews and publish-previews jobs were green. One of my tests failed: `InboxPresenterTest` "skeleton until the first page" saw `Loaded(2)` before the rows had been built off the main thread, so it got an empty list. Fixed in `94275524` by waiting for the built rows. Round 1's smoke job was cancelled by the next push.
- **Round 2, `94275524`**:
  - **Build fdroid debug APK**: the APK built, and all 25 inbox unit tests passed: `InboxRowFactoryTest` 13, `InboxDataSourceTest` 7, `InboxPresenterTest` 5. The job then failed in M6's "Unit tests of the theme (compound)" step: `ThemeTest > classMethod FAILED`, `AssertionError at MavenArtifactFetcher.java:130`, caused by `IOException at HttpURLConnection.java:2034`. That is Robolectric failing to download its Android jar from Maven during the run. It is a network error, not a test result, and this pull request does not touch `libraries/compound`.
  - **Render the networks previews**, **Publish the networks previews**, **Networks code against the rig**: green.
  - **Emulator smoke test**: green. For `smoker`: 01_signin, 02_firstrun, 03_home, 04_open_chat and 06_networks passed. For `invitee`: 01_signin, 02_firstrun and 05_invitee_auto_join passed. 02_firstrun failed once for each user on Element's "isn't responding" dialog (the known freeze at start, M4 open question 4) and passed on the automatic retry, as in earlier milestones.
- **Round 3, the commit that adds this completed log and the images**: reruns everything, including the theme test that failed on the download. See the pull request's checks.

What the smoke job's screen dumps show (round 2). The chat names are the rig's generated test chats.

- **`smoker`, 03_home**: the list (`stonechat-inbox-list`) with four rows (`stonechat-inbox-row`): the three bridged chats "Dummy Portal …", each with the preview "You accepted the invite" and the time "Yesterday", and the server's admin room with a count badge "1" ("New messages"). Above them the pill with "Chats" and the avatar button (`home_screen-settings`, described as "Settings, action required", which is the attention dot). The new chat button (`stonechat-inbox-new-chat`) is present.
- **`smoker`, 04_open_chat**: `${SMOKE_CHAT1}` was visible and tapped, the room screen's `timeline` appeared, the list was gone, then after back the list and the chat were visible again. The dump after the flow is the inbox again.
- **`smoker`, 06_networks**: passed unchanged. It tapped `home_screen-settings` in the inbox's pill, then "Networks", and the networks screen showed "Connected" with "Dummy".
- **`invitee`, 05_invitee_auto_join**: the list with the invitee's three bridged chats, previews "You accepted the invite", no "Accept" anywhere, and `${SMOKE_INVITEE_CHAT1}` visible. No dump caught the invite rows themselves. By the time the inbox was first read (after the "isn't responding" retry), M4's startup code had already accepted the invites.

Plain answers to the brief's questions:

- *Does the inbox start without a visible delay on the emulator?* Every dump of the inbox (five across both users) shows full rows. None shows the skeleton. The flows read the screen once the text "Chats" is visible, so the rows were there by the first read after the pill appeared. This is a dump, not a timing: the emulator gives no frame times, and a phone may differ.
- *Which known gaps matter on a real account?* See "Known gaps" below. None makes the app unusable. The one most likely to bite at H2 is the missing context menu: there is no way in the inbox to leave, mute or mark read a chat (the room's own settings still can).
- *Was the diff cache needed?* Not measured. I used a smaller cache than Element's `DiffCacheUpdater`: rows are kept in a map keyed by the `RoomSummary` value, so an unchanged summary reuses its built row, and only changed rooms are formatted again (see Decisions). With 4 rooms in the rig, no cost shows either way.

Images (in `stonechat/build-log/img/M05/`, Night only, as in M6; the app is dark only and the Day images use the unreviewed light palette):

- `stonechat_InboxView_Night_0.png`: loading, 12 placeholder rows.
- `stonechat_InboxView_Night_1.png`: empty, "No chats yet".
- `stonechat_InboxView_Night_2.png`: common rows: a read chat, an unread chat with a count, a chat with new activity (dot), a chat only marked unread, a muted chat, a direct chat.
- `stonechat_InboxView_Night_3.png`: rare rows: a very long name and preview, a sending message, a failed message, a direct-chat invite and a group invite with Accept and Decline.
- `stonechat_InboxView_Night_4.png`: the attention dot on the avatar button.

Not verified: anything on a phone. Scrolling a long list, paging past the first 20 rooms, the new chat button's shrinking, the create-room screen opening from it, accepting or declining an invite by hand, and the snackbars. No smoke flow covers those.

## Changes

New modules (package `ca.gureet.stonechat.features.inbox`):

- `features/inbox/api`: `InboxEntryPoint`.
- `features/inbox/impl`:
  - `DefaultInboxEntryPoint`, `InboxFlowNode`, `InboxPresenter`, `InboxState`, `InboxContent` (in `InboxState.kt`), `InboxEvent`, `InboxView`, `InboxStateProvider`.
  - `components/InboxRows.kt` (`ChatRow`, `InviteRow`, `PlaceholderRow`) and `components/InboxTopBar.kt`.
  - `datasource/InboxDataSource.kt`, `datasource/InboxRowFactory.kt`, `datasource/InboxUnreadRules.kt`.
  - `model/InboxRow.kt` (with `InboxRowKind`, `InboxPreview`, `InboxUnread`) and `ui/StonechatInboxTestTag.kt`.
  - `res/values/stonechat_inbox_strings.xml`: `stonechat_inbox_new_chat` "New chat" and `stonechat_inbox_empty` "No chats yet". "Chats" reuses `CommonStrings.common_chats`.
  - Tests: `InboxRowFactoryTest`, `InboxDataSourceTest`, `InboxPresenterTest`, and `FakeDateTimeObserver`.
- `features/inbox/test`: `FakeInboxEntryPoint`.

Stonechat files changed:

- `features/networks/uitests/build.gradle.kts`: depends on `features/inbox/impl`, so the previews render. Its package scan already covered `ca.gureet.stonechat.features`.
- `.github/workflows/stonechat-build.yml`: new step "Unit tests of the inbox modules" (`:features:inbox:impl:testDebugUnitTest`), its results in the summary and the uploaded test results.
- Smoke: `flows/03_home.yaml` rewritten for the inbox. `flows/04_spaces.yaml` deleted and replaced by `flows/04_open_chat.yaml`. `flows/05_invitee_auto_join.yaml` without the "Your spaces" steps. `run_on_emulator.sh` runs `04_open_chat`. `setup_smoke.py` writes `SMOKE_INVITEE_CHAT1`. README table updated.
- `stonechat/UPSTREAM.md`: ledger row updated.

Element files edited (matches the ledger):

- `appnav/src/main/kotlin/io/element/android/appnav/LoggedInFlowNode.kt`: the injected `homeEntryPoint` is now an `InboxEntryPoint`, plus its import. The `HomeEntryPoint` import stays for `HomeEntryPoint.Callback`. Marked `STONECHAT:`. The property name is unchanged, so the `NavTarget.Home` branch is untouched.

Size: 17 production files, about 1,560 lines including headers, previews and the preview state provider. The brief's guard was about 20 files and 1,200 lines. Element's own rule of 500 added lines per pull request is not met, see the open questions.

## Decisions

1. **Row cache keyed by `RoomSummary`, not Element's `DiffCacheUpdater`.** `RoomSummary` is a data class, so an unchanged room compares equal and reuses its row. A changed room is formatted again. This needs no diff callbacks and stays small. The cache is rebuilt completely on a date or time-zone change (the time texts change) and on a notification-settings change.
2. **Notification-settings changes rebuild through `roomList.rebuildSummaries()`, debounced 500 ms**, as Element's data source does, rather than reformatting rows directly.
3. **Stable keys (room ID) and content types in the list, with a scroll fix.** The brief asked for stable keys. Element deliberately uses no keys, because with keys a new message in the top room keeps the list scrolled to the old first row. To keep the list at the top when a new message arrives, a `SideEffect` calls `requestScrollToItem(0)` while the list is at the top and not scrolling.
4. **A chat only marked unread shows a coral time and a bright preview, and no dot.** The brief's preview list says "a chat marked unread (dot)", but its decision 4 says to copy Element's rules, and Element's `unreadIndicatorCount` gives no indicator for a chat that is only marked unread. I followed the rules. Changing it is one line in `InboxUnreadRules.indicatorCount`. Open question 2.
5. **The preview is bright (`textPrimary`) when the row is highlighted**, which is Element's `isHighlighted`: unread notifications or mentions in an unmuted chat, or marked unread. A chat with only new activity (dot, no notification) keeps the read colour, as its time does.
6. **Element's two feature flags are fixed to true** (`UnreadIndicatorCount` and `ShowAllActivityInRoomListFeature`). Both default to true and Stonechat cannot change them, and reading them would add a dependency on the feature-flag service for no behaviour.
7. **Knocked rooms (the user asked to join) show as chat rows**, with the room's normal preview. Element shows them with a "request sent" line. There is no knock in Stonechat's flows yet.
8. **Snackbars are shown** through Element's `SnackbarDispatcher`, so the invite view's errors and confirmations still appear.
9. **Left out: the mention mark, the call icon, and the "room upgraded" (tombstoned) text.** The brief says mentions have no special mark yet. Calls and upgraded rooms are rare and need more of Element's row code.
10. **`InboxEntryPoint.createNode` takes `HomeEntryPoint.Callback`**, as the brief said, so `LoggedInFlowNode`'s callback block is reused unchanged.

## Known gaps

What Element's home screen had and the inbox does not, and where it comes back:

| Gap | Comes back in | Matters on a real account? |
|---|---|---|
| Spaces and space filters | not planned | No. Spaces are still reachable from rooms. |
| Room list filters (unread, people, rooms, favourites) | M7 (Unread chip), M8 (favourites) | A little, with many chats. |
| Search | M8 | Yes with many chats, but scrolling works. |
| Context menu: mark read or unread, favourite, mute, leave, report | M8 | Most likely to bite at H2. Leave and mute still work from the room's details. |
| Recovery and "confirm recovery key" banners, battery and notification banners | M8 | Verification still happens in Element's first-run flow and in Settings. The avatar's attention dot still shows. |
| Offline indicator | M8 | No, the room screen shows its own. |
| Multi-account switching and "add account" | not planned | No. |
| "Invite friends" and "Report a problem" from the old top bar menu | not planned | No. "Report a problem" is still in Settings. |
| Swipe-avatar and multi-account announcements | not planned | No. |
| Mention mark | M7 or M8 | Mentions still show as highlighted with a count. |

## Problems and open questions for the Director

1. **Size.** About 1,560 production lines against the brief's 1,200 and Element's 500 per pull request. The extra is mostly the previews and their state provider (about 160 lines) and the copy of `HomeFlowNode`'s room opening. I did not split the pull request, because the screen does not work without all its parts.
2. **Marked-unread dot.** Element shows no dot for a chat that is only marked unread (decision 4). Should Stonechat show a dot there, as the brief's preview list suggests?
3. **Keys and the scroll fix.** Decision 3 should be looked at on a phone. If a new message in the top chat ever leaves the list scrolled one row down, the fix is not working.
4. **Theme test flake.** M6's `ThemeTest` step fails when Robolectric cannot download its Android jar. The step could share the cache that the other Robolectric steps use, or run after them. I did not change M6's step.
5. **The uitests module name.** `features/networks/uitests` now renders the inbox's previews too. A rename to something like `stonechat/uitests` was out of scope.
6. **Admin room preview.** On the rig the server's admin room shows as a chat whose preview is the server's own notice text. On a real server this room will show too until M7 hides it.

## For the next hand test

On a phone, signed in to an account with many chats:

1. After sign-in, the list of chats appears, newest first, under a pill that reads "Chats". No Element home screen, no space filters.
2. Scroll down a long list. It should be smooth, with no blank rows, and rooms past the first 20 should load as you go. The "New chat" button shrinks to its icon while scrolling down and grows again when scrolling up.
3. Scroll back to the top, then have someone send a message to a chat. That chat moves to the top and the list stays at the top (open question 3).
4. Unread chats show a coral time, a bright preview and a count badge. Muted chats show a bell-off icon and no badge. Read chats show grey text.
5. Tap a chat. It opens. Back returns to the list. Back again leaves the app.
6. Tap the avatar at the right end of the pill. Settings opens.
7. Tap "New chat". Element's create-room screen opens.
8. Get an invite from someone. It shows as a row with Accept and Decline. Accept opens the room. Decline asks for confirmation first, then the row goes.

## Handoff

1. The inbox is `features/inbox`. `LoggedInFlowNode`'s `homeEntryPoint` is an `InboxEntryPoint`. `features/home` is unused but still built.
2. For M7's network badge and hidden-room rule: `InboxRowFactory.create(summary: RoomSummary): InboxRow` is a pure function. Add a badge field to `InboxRow` and fill it there. Hide rooms in `InboxDataSource.emitRows`, where summaries become rows, so the factory stays one room in, one row out.
3. Unread rules are in `InboxUnreadRules`, copied from Element with their sources named. `InboxRowFactoryTest` covers each case.
4. `InboxDataSource` is session-scoped. Its row cache is keyed by `RoomSummary`. Paging is `updateVisibleRange` with page size 20, threshold 60, and the 300 ms debounced `subscribeToVisibleRooms` over 40 rooms.
5. Test tags: `stonechat-inbox-list`, `stonechat-inbox-row`, `stonechat-inbox-new-chat` (in `StonechatInboxTestTag`), and Element's `home_screen-settings` on the avatar button.
6. Smoke flows M7 should extend: `03_home` (the rows, where M7 can assert badges and that bridge bots are hidden) and `05_invitee_auto_join`. `04_open_chat` opens `${SMOKE_CHAT1}`. `setup_smoke.py` now writes `SMOKE_INVITEE_CHAT1`.
7. The rig shows four rooms for `smoker`: three bridged chats and the server's admin room. M7's hiding should leave the admin room question open (open question 6).
8. CI runs the inbox tests in the step "Unit tests of the inbox modules". Previews render through `features/networks/uitests`.
9. This chat was summarised once near the end. After the summary it only read CI results, copied the images, completed this log, and asked for merge permission.
