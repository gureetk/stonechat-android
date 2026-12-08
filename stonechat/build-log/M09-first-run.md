# M9 First run

Status: in progress
Date: 2026-12-08
Branch and pull request: `m/09-first-run`, pull request to follow
Upstream base: Element X v26.11.1, `stonechat` at `989661e9` (M8b)

Brief: the project doc `claude/briefs/M09-first-run.md` (written by this builder, because none existed).

## Result
Written, not yet verified by CI:
- A welcome screen for the first account with the app name, the tagline, one coral "Continue" pill and the open source line, in place of Element's logo-and-gradient page.
- "Choose your networks": a grid of round tiles, one per bridge the server lists, with a tick on connected ones, "Skip for now" that becomes "Done", and states for loading, no bridge and could not ask. It opens by itself once per session, the first time the inbox opens, and from the empty inbox.
- The empty inbox as the mockup draws it: a link icon, "No chats yet", a sentence, a coral "Connect a network" pill and a "Start a Matrix chat" text button, with no floating New chat button.

## How it was verified
Nothing has run yet.

## Changes
New: module `libraries/stonechatui` (`StonechatPillButton`, `StonechatWelcomeView`); `features/networks` `picker/` (node, presenter, state, view, state provider), `firstrun/FirstRunStore.kt`, api `FirstRunPrompt` and a second method on `NetworksEntryPoint`, fakes; `features/login/impl` `StonechatWelcomeScaffold.kt`; previews in `features/networks/uitests` (`firstrun/WelcomePreviews.kt`); unit tests for the tiles, the presenter and the store.
Edited in `features/inbox`: `InboxFlowNode` (opens the grid), `InboxView` (empty state, no New chat button while empty).
Element files edited (ledger in `UPSTREAM.md`): `OnBoardingView.kt` and `features/login/impl/build.gradle.kts`.
Smoke flows `01_signin` (button "Continue") and `02_firstrun` (skips the grid).

## Decisions
See the brief's "Decisions made in this brief". In short: Element's server and password screens stay; QR sign-in is hidden; the grid shows once per session; one tile per bridge in the registry's order; no new colours.

## Problems and open questions for the Director
- The mockup's server field on the welcome screen is not built (a separate Element screen follows).
- QR sign-in is hidden until it is known that the owner's server supports it.

## For the next hand test
(To fill in.)

## Handoff
(To fill in.)
