# M9 First run

Status: done
Date: 2026-12-08
Branch and pull request: `m/09-first-run`, PR #14 (squash-merged after green CI, no audit, on the owner's go-ahead)
Upstream base: Element X v26.11.1, `stonechat` at `989661e9` (M8b)

Brief: the project doc `claude/briefs/M09-first-run.md` (written by this builder, because none existed).

## Result
What exists now:
- A welcome screen for the first account with the app name, the tagline, one coral "Continue" pill and the open source line, in place of Element's logo-and-gradient page.
- "Choose your networks": a grid of round tiles, one per bridge the server lists, with a tick on connected ones, "Skip for now" that becomes "Done", and states for loading, no bridge and could not ask. It opens by itself once per session, the first time the inbox opens, and from the empty inbox.
- The empty inbox as the mockup draws it: a link icon, "No chats yet", a sentence, a coral "Connect a network" pill and a "Start a Matrix chat" text button, with no floating New chat button.

## How it was verified
CI on commit `7a3c1250` (PR #14), all green:
- Build fdroid debug APK: the debug build, and the unit-test steps of the workflow (networks api and impl, inbox impl, the preferences tests), including the new `PickerTilesTest`, `PickNetworksPresenterTest` and `FirstRunStoreTest`.
- Networks code against the rig: green.
- Render the networks previews and publish: green. The images are under `stonechat/build-log/img/M09/` (Night is the one to compare; Day is not designed): `stonechat_StonechatWelcomeView_{Night,Day}_0..2` (first start, signing in to a default server with a spinner, with developer and close buttons and Create account), `stonechat_PickNetworksView_{Night,Day}_0..5` (nothing connected, one connected so the footer says Done, signed-out and unreachable tiles, loading, no network on the server, could not ask), and `stonechat_InboxView_{Night,Day}_*` (re-rendered; `_1` is the new empty inbox).
- Emulator smoke test: green for both rig users, with the new `01_signin` ("Continue") and `02_firstrun` (waits for "Choose your networks", asserts its screen tag and the rig's "Dummy" tile, taps Skip for now, reaches the inbox).
Compared by eye with the mockups `SignIn`, `PickNetworks` and `Empty` (Night images): same title, tagline, coral pills, tile grid, footer sentence and empty-inbox layout. Differences: no server field on the welcome screen (decision 1), tiles are neutral discs with the first letter (the mockup's coloured discs are placeholders), the welcome screen's tagline wraps at this width.
Not verified: a phone; a real bridge login started from the grid; the grid showing exactly once after a real first sign-in on a fresh install beyond what the smoke flow saw; Day images; what the welcome screen looks like with a server that forces a default account provider on a device (previewed only).

## Changes
New: module `libraries/stonechatui` (`StonechatPillButton`, `StonechatWelcomeView`); `features/networks` `picker/` (node, presenter, state, view, state provider), `firstrun/FirstRunStore.kt`, api `FirstRunPrompt` and a second method on `NetworksEntryPoint`, fakes; `features/login/impl` `StonechatWelcomeScaffold.kt`; previews in `features/networks/uitests` (`firstrun/WelcomePreviews.kt`); unit tests for the tiles, the presenter and the store.
Edited in `features/inbox`: `InboxFlowNode` (opens the grid), `InboxView` (empty state, no New chat button while empty).
Element files edited (ledger in `UPSTREAM.md`): `OnBoardingView.kt` and `features/login/impl/build.gradle.kts`.
Smoke flows `01_signin` (button "Continue") and `02_firstrun` (skips the grid).

## Decisions
See the brief's "Decisions made in this brief". In short: Element's server and password screens stay; QR sign-in is hidden (the welcome view draws the button only when a callback is passed); the grid shows once per session, marked before it opens; one tile per bridge in the registry's order; no new colours.
Also: the new module is `libraries/stonechatui`, because the pill button is drawn by three modules (login, networks, inbox) and none may depend on another's UI. The welcome screen's logic stays in `features/login/impl` (`StonechatWelcomeScaffold`), which maps Element's `OnBoardingState` to it, so Element's presenter and its tests are untouched.
The brief was written by this builder because none existed. Size: about 1,100 production lines including previews and strings (the welcome scaffold and view about 190, the grid about 560 with its state, view, presenter and provider, the store 50, the inbox edits about 110), past Element's 500-line guard; it was not split because the three screens share the pill and the first-run prompt.

## Problems and open questions for the Director
- The mockup's server field on the welcome screen is not built (Element's server screen follows). Merging them is a login-flow change; say if the owner wants it.
- QR sign-in is hidden until it is known that the owner's server supports it. One argument to restore.
- `AddFirstAccountScaffold`, `OnBoardingContent` and `OnBoardingLogo` in `OnBoardingView.kt` are now unused for the first account. Left, not deleted, to keep upstream merges small. The "Add account" case still uses Element's page.
- The grid's "Done" appears once any tile is connected, as `app-screens.md` planned; the "tick and Done" state was not drawn on the canvas, so its look (a small coral tick on the disc's corner) is this builder's.
- "Report a problem" and the version line are kept at the foot of the welcome screen (the version tap unlocks the report button), as Element has it. M13 may hide them.
- The Settings > Networks list still shows its own "Missing a network?" footer; nothing there changed.

## For the next hand test
1. Open the app on a fresh install. The welcome screen says Stonechat and has one coral "Continue". Tap it; the server screen follows as before.
2. After signing in (and any verification screens), "Choose your networks" shows once, with a tile for each network the server's bridges offer. Tap one and sign in; back arrow returns to the grid with a tick on it and "Done" at the foot. "Skip for now" or Done goes to the inbox.
3. With no chats, the inbox says "No chats yet" with "Connect a network" (reopens the grid) and "Start a Matrix chat". There is no floating New chat button until there are chats.
4. Signing out and in again on the same install shows the grid again only if the session's files were cleared; the same session never sees it twice by itself.

## Handoff
1. `libraries/stonechatui`: `StonechatPillButton` (coral pill) and `StonechatWelcomeView`. Colours are tokens only.
2. The welcome screen: `features/login/impl/.../ca/gureet/stonechat/features/login/StonechatWelcomeScaffold.kt` maps `OnBoardingState`; `OnBoardingView` calls it for the first account. QR: pass `onSignInWithQrCode` there to bring the button back.
3. Grid: `features/networks/impl/.../picker/` (`pickerTiles` is the pure part). `NetworksEntryPoint.createFirstRunNode(parent, buildContext, FirstRunCallback)` opens `NetworksFlowNode` at `NavTarget.Picker`; a tile pushes the existing `Login` target.
4. When the grid opens by itself: `FirstRunPrompt` (networks api), file `stonechat_first_run.json` in the session's files directory, asked in `InboxFlowNode.onBuilt`. Marked shown before it opens.
5. Empty inbox: `EmptyInbox` in `InboxView.kt`; `InboxView(onConnectNetworkClick)` has a default; the floating button is not drawn for `InboxContent.Empty`.
6. Test tags: `stonechat-picker`, `-picker-tile`, `-picker-skip`, `-picker-done`, `stonechat-inbox-empty-connect`, `-empty-new-chat`.
7. Smoke: `01_signin` taps "Continue"; `02_firstrun` ends on the grid and skips it. Every later flow starts after the grid has been shown, so none sees it.
8. Light theme: the welcome, grid and empty inbox use tokens and so follow M13's light palette; their Day images are unreviewed.
9. M10 (chat restyle) is next in the plan; it does not touch these files.
