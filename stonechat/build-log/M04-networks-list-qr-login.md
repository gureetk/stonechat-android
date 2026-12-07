# M04 Networks list and QR login

Status: in progress
Date: 2026-12-07
Branch and pull request: `m/04-networks-list-qr-login`, pull request to follow
Upstream base: Element X v26.11.1 (`stonechat` at `458e97f`, after T1)

Brief: `knowledge/claude/briefs/M04-networks-list-and-qr-login.md` (in the project files), written by this chat at the coordinator's request.

## Result

Not verified in CI yet. What the code does:

- The app starts the networks work for each session (`LoggedInFlowNode`): it finds the bridges, joins each bridge space the user is invited to and accepts the bridge bot's chat invites, with retries, and again when a bridge makes new chats. A user who is only invited (T1's finding) gets the space and the chats without tapping Accept.
- Chats and spaces the user leaves or declines stay left (owner decision). They are remembered in the session's files directory, which Clear cache does not empty.
- Settings has a new "Networks" entry. The Networks screen lists the bridges in three groups (Connected, Needs attention, Available on your server), with Connect, Sign in again, Disconnect and Try again.
- "Add a bridge by address" (owner decision): https only, a confirmation that names where the sign-in token goes, then one `whoami` that must name the user's own homeserver.
- The login screen runs the bridge's login: a QR code (or a code, or a spinner) with the bridge's instructions and "Waiting for your phone", a new QR when the bridge sends one, success, failure with Try again, and "not supported yet" for steps of later milestones (`user_input`, `cookies`).

## How it was verified

Nothing has run yet.

Not verified: everything. A real WhatsApp login cannot run in CI.

## Changes

New in `features/networks` (Stonechat's modules):

- `api`: `NetworksSessionStarter`, `NetworksEntryPoint`, `BridgeRegistry.refreshMemberships()`, the Settings entry string.
- `impl`: `di/NetworksSession` (one per session), `di/SessionBridgeRegistry` (binds `BridgeRegistry`), `start/` (startup loop and its binding), `registry/LeftRoomMemory`, `manual/ManualBridges`, `persist/SmallJsonFile`, `login/` (runner, presenter, view, node), `list/` (presenter, view, node, sections), `NetworksFlowNode`, `DefaultNetworksEntryPoint`, `ui/SecureWindow`, `ui/StonechatTestTag`, strings.
- `test`: `FakeNetworksEntryPoint`, `FakeBridgeRegistry.refreshMemberships`.
- New module `features/networks/uitests`: renders every networks preview with Paparazzi.
- CI: `stonechat-build.yml` gains the preferences test, the `previews` job and the new smoke flows.
- Smoke: flow `05_invitee_auto_join` replaces T1's `05_no_space_filter`; new flow `06_networks`; `run_on_emulator.sh` forwards the bridge port with `adb reverse`.

Element files edited (each marked `STONECHAT:`, all in the ledger in `UPSTREAM.md`):

- `appnav/src/main/kotlin/io/element/android/appnav/LoggedInFlowNode.kt`
- `features/preferences/impl/build.gradle.kts`
- `features/preferences/impl/src/main/kotlin/io/element/android/features/preferences/impl/PreferencesFlowNode.kt`
- `features/preferences/impl/src/main/kotlin/io/element/android/features/preferences/impl/root/PreferencesRootNode.kt`
- `features/preferences/impl/src/main/kotlin/io/element/android/features/preferences/impl/root/PreferencesRootView.kt`
- `features/preferences/impl/src/test/kotlin/io/element/android/features/preferences/impl/DefaultPreferencesEntryPointTest.kt`

## Decisions

1. **One `NetworksSession` per session** holds the discovered-bridges list, the manual bridges, the left-room memory, the provisioning client and the registry, so the client and the registry share one list of bridges that may receive the token.
2. **Left rooms**: three ways in. The SDK's membership observer (leave and decline in this app), a refresh that sees `LEFT` or `BANNED`, and an invite to a room a refresh saw joined before (left on another device, invited again). Rooms are checked again just before each join batch.
3. **Membership-only pass** (`refreshMemberships`): reuses the bridges that answered `whoami` in this run, so new chats are accepted without asking every bridge again. Before any refresh it runs a full one.
4. **Offline with manual bridges**: when the homeserver cannot be asked, only the bridges added by hand are asked. The other bridges keep their known data and are not called, because they are only allowed to receive the token once discovery lists them again.
5. **Login secrets**: the login screen sets `FLAG_SECURE` while a QR code or code is shown. The QR data is never in saved state, logs or `toString`. A login ID for "Sign in again" goes through navigation as a random key that maps to the ID in memory only.
6. **Leaving the login screen ends the login** on the bridge (`cancelLogin`), from the session scope so it finishes after the screen is gone. A screen rotation therefore starts a fresh login with a new QR code.
7. **An address typed without a scheme is taken as https.**
8. **Previews in CI**: Element's `tests/uitests` scans only `io.element.android`, so Stonechat has its own small Paparazzi module. Builders cannot download artifacts, so the job pushes the images to the branch `ci-previews/MNN`, and the builder copies them into the pull request.
9. **Smoke login check uses the smoker** ("Connect another account") instead of a third rig user, which would cost another sign-in and identity reset on the emulator.
10. **Size**: about 2,800 lines of production code with comments, more than the brief's estimate of 2,000. Kept in one pull request because the rules ask for one per milestone.

## Problems and open questions for the Director

## For the next hand test

## Handoff
