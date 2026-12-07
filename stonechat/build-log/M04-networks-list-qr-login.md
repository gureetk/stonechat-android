# M04 Networks list and QR login

Status: partial (built and green; the owner's first audit found issues that are not fixed yet; not merged)
Date: 2026-12-07
Branch and pull request: `m/04-networks-list-qr-login`, [#8](https://github.com/gureetk/stonechat-android/pull/8) (draft, not to be merged before the owner's audit)
Upstream base: Element X v26.11.1 (`stonechat` at `458e97f`, after T1)

Brief: `knowledge/claude/briefs/M04-networks-list-and-qr-login.md` (in the project files), written by this chat at the coordinator's request.

## Result


- The app starts the networks work for each session (`LoggedInFlowNode`): it finds the bridges, joins each bridge space the user is invited to and accepts the bridge bot's chat invites, with retries, and again when a bridge makes new chats. A user who is only invited (T1's finding) gets the space and the chats without tapping Accept.
- Chats and spaces the user leaves or declines stay left (owner decision). They are remembered in the session's files directory, which Clear cache does not empty.
- Settings has a new "Networks" entry. The Networks screen lists the bridges in three groups (Connected, Needs attention, Available on your server), with Connect, Sign in again, Disconnect and Try again.
- "Add a bridge by address" (owner decision): https only, a confirmation that names where the sign-in token goes, then one `whoami` that must name the user's own homeserver.
- The login screen runs the bridge's login: a QR code (or a code, or a spinner) with the bridge's instructions and "Waiting for your phone", a new QR when the bridge sends one, success, failure with Try again, and "not supported yet" for steps of later milestones (`user_input`, `cookies`).

## How it was verified

All four checks green on the first CI run, at `b053577` (2026-12-07):

- **Build fdroid debug APK**: green. Then `:features:networks:api:testDebugUnitTest`, `:features:networks:impl:testDebugUnitTest` (M3's tests plus the new ones: `LeftRoomMemoryTest`, `DefaultBridgeRegistryLeftRoomsTest`, `ManualBridgesTest`, `NetworksStartupTest`, `LoginRunnerTest`, `LoginScreenStepTest`, `NetworkSectionsTest`) and Element's `DefaultPreferencesEntryPointTest`: all passed. Test counts are in the run's summary page, which a builder cannot read.
- **Networks code against the rig** (M3's workflow): green.
- **Render the networks previews**: 30 images (10 login states and 5 list states, day and night), committed under `stonechat/build-log/img/M04/`.
- **Emulator smoke test**: every flow passed, including the two new ones. From the job log:
  - `06_networks` (smoker): Settings → Networks showed "Connected", "Dummy" with the account name, "Add a bridge by address". "Connect another account" → the display-and-wait flow showed the code and "Waiting for your phone"; back cancelled it (`login/cancel localhost: HTTP 200`, `login cancelled: ok`).
  - `05_invitee_auto_join` (only invited): the app logged `refresh: ... spacesJoined=1`, then `accepted 3 of 3 bridge invites`, then a membership pass with nothing left. The "Accept" rows went away and "Your spaces" listed `Dummy (rig-not-a-real-password)`.
  - Discovery on the emulator: `https://example.org` answered 404, then `http://10.0.2.2:8008` gave the list; the bridge was reached at `http://localhost:29320` through `adb reverse`.

Run 2, at `29a1ec3` (images and log only): build, unit tests, rig and previews green; the smoke test failed in its first step, `01_signin`, because the emulator showed "System UI isn't responding" over the app right after boot (screen dump in the job log). `01_signin` now taps "Wait" when that dialog is up (`d466e1c`), as `02_firstrun` already did for the app's own ANR dialog. Run 3, at `8590700`: the same step failed one screen later, under "Pixel Launcher isn't responding". Run 4, at `e37fde0`, set `hide_error_dialogs` and waited 30 seconds after boot: sign-in passed, but the app then vanished during `02_firstrun`. The system log shows `ANR in ca.gureet.stonechat.debug` while running WorkManager's job service, with the main thread in Element's `DefaultNotificationChannels.createNotificationChannels` (`runBlocking`), and with dialogs hidden the system kills the app instead of asking. That ANR is Element code on a slow emulator (T1 saw the same dialog and its flows tap "Wait"). So the dialogs are back on, and the emulator now settles for 60 seconds after boot. None of runs 2 to 4 failed in Stonechat code.

Run 5, at `6890eee`: all four checks green again. Every smoke flow passed (the app accepted 3 of 3 invites for the only-invited user; the display-and-wait login was cancelled on back). The preview images were identical to run 1's.

Run 6, at `fea1f27` (log only): the previews job failed because Maven Central answered HTTP 429 (Too Many Requests) for the Paparazzi artifacts, and the smoke test failed in `02_firstrun` under "Stonechat dbg isn't responding". The ANR trace is Element's `DefaultNotificationChannels.createNotificationChannels` (a `runBlocking` read of app preferences on the main thread, from WorkManager's job service), the same as in run 4; the flows tapped "Wait" only once, before the dialog appeared. `02_firstrun`, `03_home` and `05_invitee_auto_join` now tap "Wait" whenever the dialog shows while they wait for their first screen (up to five times).

Run 7, at `19d13a2`: all four checks green (build and unit tests, rig, previews, smoke).

Images (Paparazzi, Nexus 5 size):

- `stonechat_NetworksListView_{Day,Night}_0..4.png`: all three groups; available only, refreshing; none published; could not ask; all three groups, refreshing.
- `stonechat_NetworkLoginView_{Day,Night}_0..9.png`: QR code; choose a flow; starting; code; connected; expired; bridge error; step not supported; no supported flow; QR with one flow.

Not verified:

- A real WhatsApp (or any real bridge's) QR login, a refreshed QR code and a completed login on a device. The rig bridge cannot finish display-and-wait; the step loop is unit-tested only.
- Adding a bridge by address in the app (the rig is http, and manual bridges must be https). Unit-tested only.
- Leaving a bridged chat in the app and seeing it stay left. Unit-tested only (memory, registry and startup); not on the emulator.
- `FLAG_SECURE` on a phone (Maestro reads the accessibility tree, so it neither proves nor disproves it).
- Anything on the owner's phone or server.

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

1. **Rotation restarts a login.** The login lives in the screen's presenter, so a rotation ends it and starts a new one with a new QR code. Fine for QR; for a pairing code the user would have to type the new code. Keep the login across rotation later?
2. **Account names on the Networks screen** are the bridge's login names, which are phone numbers for WhatsApp. That is the point of the row, but the screen can be seen over a shoulder. Hide part of the number?
3. **"Left elsewhere" rule.** A bridge room the app saw joined and later sees only invited is treated as left on another device and never re-joined. If a bridge ever kicks and re-invites a user by itself (for example after recreating a portal), that chat would stay out until the user accepts it by hand. Not seen with the rig bridge.
4. **Element's notification channels can make the app not respond at start** on a slow device: `DefaultNotificationChannels` reads preferences with `runBlocking` on the main thread (seen twice on the CI emulator, runs 4 and 6). Upstream code; the smoke flows work around it. Worth watching on the owner's phone.
5. **The device logs name hosts** (`well-known example.org: HTTP 404`, `whoami localhost: HTTP 200`), as M3 decided. On a real install these are the user's server and bridge hosts in bug reports. Keep?
6. **Size**: about 2,800 lines of production code, over the brief's 2,000.
7. Previews show "+1 555 0100" as a sample account name (a fictional number).

## Owner's audit (Gemini Neon, 2026-12-07): to fix

The audit read the code at `19d13a2` (its local Gradle run failed on a Maven Central 429, so nothing was executed). The full report is the owner's message in the project chat. Each finding must be checked against the code before it is fixed; reject any that are wrong and say why in Decisions. Line numbers are as of `19d13a2`.

Blockers:
1. `LoginRunner.run`: the `display_and_wait` loop has no total cap, and `TimedOut` (also mapped from proxy 408/504 and `InterruptedIOException`) retries with no delay. Add a step cap (end as expired and cancel the process) and a minimum pause.
8. `SecureWindow`: `onDispose` always clears `FLAG_SECURE`, but Element's `LockScreenService.handleSecureFlag` (from `MainActivity`) sets it on API 24 to 32 when a PIN is set. The comment "nothing else sets this flag" is wrong. Ref-count per window and only clear a flag this code set.

Should fix:
2. `LoginRunner`: the open process is not cancelled on `StepNotSupported`, timeout exhaustion or other wait errors; `NotFound` leaves `openProcessId` set; `start()` ends the process before cancelling the job; `cancelLogin` in the session scope has no try/catch.
3. `NetworksFlowNode`: after process death, "Sign in again" loses the in-memory reconnect login id and starts a new login instead. Pop back or show a "start again" state.
4. `NetworkLoginPresenter`: starting (or restoring) a login before discovery has run gives `RefusedRequest` and flashes `NoSupportedFlow`. Wait for a refresh first.
5. `NetworkLoginPresenter`: rotating on "connected" starts a second login (keep a saveable `completed` flag); a refresh that empties `flows` mid-login shows `NoSupportedFlow` without abandoning the runner.
9. `FLAG_SECURE` is set in the same frame that first draws the code. Turn it on from `Starting` onwards.
11. `ManualBridges.add` puts the unverified URL into `DiscoveredBridges` during `whoami`; probe without touching the allow-list. `NetworksListPresenter` handles `ConfirmBridgeAddress` without checking the dialog it confirms.
12. `NetworkLoginNode.Inputs.toString()` shows `existingLoginId` (a phone number for WhatsApp). Redact it.
14. Rooms the app joins itself are not recorded as joined in `LeftRoomMemory`, so leaving one on another client before the next pass can be undone. Record confirmed joins.
15. `joinWithRetry` does not re-check "remembered left" after a rate-limit wait.
17. `refresh()` joins an in-flight refresh even when the caller's change (login done, disconnect, remove, add) came after that pass read the bridges. Run one more pass when asked during a pass.
18. Removing a manual bridge while offline leaves it on screen. Forget it directly.
23. No `NetworkLoginPresenterTest` or `NetworksListPresenterTest` (the brief asks for the presenters' main states).
24. Test gaps: separate `cleanupScope` in `LoginRunnerTest`; `Cookies`/unsupported steps; redaction of login id, phone and URL in `NetworkRow.toString()`; `DisplayType.NOTHING` with data; `ManualBridges` cancellation and blank homeserver; `BANNED`, the joined cap, decline during a rate-limit wait; `requestRefresh()` during a refresh.

Nits: 6 double-tap Connect pushes two logins; 7 empty network name in "connected" and the QR description, and key auto-start on the flow id; 10 QR data too large for ZXing crashes (cap before `ShowQrCode`); 13 raw login id in `LazyColumn` keys; 16 left-room file size at the cap with long room ids, and a log line printing the wrong count; 19 two provisioning clients per session (share one); 20 `isRefreshing` shared by overlapping refreshes, and `reachableThisRun` read twice; 21 previews job: tighter branch regex, token out of argv, write permission only on the push step; 22 log run 7 (done above).

The audit found no problem with scope, headers, the ledger, dependencies, or the previews job's fork safety.

## For the next hand test

On a phone with the M4 APK, signed in to a server that publishes a WhatsApp bridge:

1. Settings → **Networks**. Expect WhatsApp under "Available on your server" (or "Connected" if already linked).
2. Tap **Connect** next to WhatsApp. Expect a QR code, "Waiting for your phone" and WhatsApp's instructions. A screenshot of this screen should come out black.
3. On the phone with WhatsApp: Settings → Linked devices → Link a device, scan. Expect "WhatsApp is connected", then Done back to the list with WhatsApp under Connected.
4. Back on the chat list, within a minute: the WhatsApp space under "Your spaces" and the WhatsApp chats, with no invites to accept.
5. Leave one WhatsApp chat, then send a message to it from WhatsApp. Expect it to come back only as an invite, never joined by itself.
6. Networks → tap WhatsApp → Disconnect. Expect it to move to Available.

## Handoff

1. Each session starts `NetworksSessionStarter.start()` from `LoggedInFlowNode`. Screens ask for more work with `requestRefresh()`; the registry also has `refreshMemberships()` for new chats.
2. `NetworksSession` (impl, `@SingleIn(SessionScope)`) owns the one `DiscoveredBridges`, the provisioning client, the registry, the manual bridges and the left-room memory. Anything new that calls a bridge must go through it.
3. Left rooms: `stonechat-left-rooms.json` in `sessionPaths.fileDirectory`. Manual bridges: `stonechat-manual-bridges.json`, same place. The registry's index stays in the cache directory.
4. The login screen runs `display_and_wait` only. `user_input` (M12) and `cookies` (M15) show "not supported yet"; `LoginRunner` is where they go.
5. Previews: add new Stonechat screens to a Paparazzi module like `features/networks/uitests`. The `previews` job pushes images to `ci-previews/MNN`; copy them with `git fetch origin ci-previews/MNN && git checkout FETCH_HEAD -- stonechat/build-log/img/MNN`. The job renders only `features/networks` today; extend its Gradle command for new modules.
6. Smoke: `run_on_emulator.sh` forwards port 29320 with `adb reverse`. The invitee flow is now fatal.
7. The Settings entry is `PreferencesRootView`'s `onOpenNetworks`; navigation is `PreferencesFlowNode.NavTarget.Networks`.
8. PR #8 is open and must not be merged. The next chat fixes the audit findings listed in "Owner's audit" above, adds the presenter tests and regression tests, gets CI green, logs it, and then sets this log back to done.
9. When the fixes are green, write `antigravity/M04-fixes-audit-prompt.md` in the project files: a short follow-up prompt for the same auditor (Neon) that checks each finding above against the new code and looks for anything the fixes broke, modelled on `antigravity/M03-fixes-audit-prompt.md`. The owner then plans a fresh audit by another model with the existing `antigravity/M04-audit-prompt.md`.
10. This chat stopped here because its conversation was summarised (RULES section 8).
