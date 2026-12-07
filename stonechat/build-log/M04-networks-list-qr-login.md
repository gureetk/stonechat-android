# M04 Networks list and QR login

Status: done (the owner's first audit is fixed; not merged: the owner runs a follow-up audit and a fresh one first)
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
- After the owner's audit: the login waits at least 2 seconds between two calls to the bridge and gives up after 60, and ends its process on the bridge whenever it stops without completing. Leaving the login screen no longer clears Element's PIN-lock screenshot protection. A "Sign in again" that Android restored after stopping the app says to start again instead of adding a second account.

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

Run 8, at `8a41dcf` (the audit fixes): the unit tests did not compile (a JVM name clash between the secure-flag fake's `isSecure` setter and `setSecure`; the method is now `applySecure`). Run 9, at `eb6933f`: build, rig and previews green; 7 of 239 networks unit tests failed, all from test timing (cleanup in `backgroundScope` needs `runCurrent()` after `advanceUntilIdle()`; a state that Molecule never emits; a fake that listed every bridge). Fixed in `b33e56f`. Run 10, at `b33e56f`: build, all unit tests (networks `api` and `impl`, 239 tests, the 4 rig tests skipped there as before, and `DefaultPreferencesEntryPointTest`), rig, previews and the image publishing job green. The smoke test failed twice in `02_firstrun` (first run and one re-run), as in runs 4 and 6: the app stalls before the logged-in screens, with Element's `DefaultNotificationChannels.createNotificationChannels` (`runBlocking` on the main thread, from WorkManager's job service) in the ANR trace of the first attempt and "device is not responding" from the emulator's memory killer in the second. In all four such failures (runs 4, 6 and both attempts here) the app never reached `LoggedInFlowNode`, so no Stonechat networks code had started (no `StonechatBridges` line in the app log). Run 11, at `eb1af43` (log only): the same, the smoke test failed in `02_firstrun` with two ANRs in the same Element code and no networks line in the app log. `run_on_emulator.sh` now restarts the app and tries `02_firstrun` once more (Decision 17). Run 12, at `f79eaa7`: all checks green (build and unit tests, rig, previews and their publishing, smoke). Every smoke flow passed for both users on the first attempt; the restart was not needed. The log-only commit after it changes no code.

Images (Paparazzi, Nexus 5 size):

- `stonechat_NetworksListView_{Day,Night}_0..4.png`: all three groups; available only, refreshing; none published; could not ask; all three groups, refreshing.
- `stonechat_NetworkLoginView_{Day,Night}_0..11.png`: QR code; choose a flow; starting; code; connected; expired; bridge error; step not supported; no supported flow; QR with one flow; sign-in-again lost (new, run 10); connected with no network name (new, run 10).

Not verified:

- A real WhatsApp (or any real bridge's) QR login, a refreshed QR code and a completed login on a device. The rig bridge cannot finish display-and-wait; the step loop is unit-tested only.
- Adding a bridge by address in the app (the rig is http, and manual bridges must be https). Unit-tested only.
- Leaving a bridged chat in the app and seeing it stay left. Unit-tested only (memory, registry and startup); not on the emulator.
- `FLAG_SECURE` on a phone (Maestro reads the accessibility tree, so it neither proves nor disproves it), and that it survives the login screen with a PIN set on Android 12 or older. The counting is unit-tested only.
- Process death on the login screen (the restored "Sign in again" and the kept "connected" state). Unit-tested only.
- Anything on the owner's phone or server.

## Changes

New in `features/networks` (Stonechat's modules):

- `api`: `NetworksSessionStarter`, `NetworksEntryPoint`, `BridgeRegistry.refreshMemberships()`, the Settings entry string.
- `impl`: `di/NetworksSession` (one per session), `di/SessionBridgeRegistry` (binds `BridgeRegistry`), `start/` (startup loop and its binding), `registry/LeftRoomMemory`, `manual/ManualBridges`, `persist/SmallJsonFile`, `login/` (runner, presenter, view, node), `list/` (presenter, view, node, sections), `NetworksFlowNode`, `DefaultNetworksEntryPoint`, `ui/SecureWindow`, `ui/StonechatTestTag`, strings.
- `test`: `FakeNetworksEntryPoint`, `FakeBridgeRegistry.refreshMemberships`.
- New module `features/networks/uitests`: renders every networks preview with Paparazzi.
- Smoke: `run_on_emulator.sh` restarts the app once when `02_firstrun` fails (Decision 17).
- CI: `stonechat-build.yml` gains the preferences test, the `previews` job (read-only token), the `publish-previews` job (the only one that may write; it pushes the images) and the new smoke flows.
- After the audit: `di/NetworksBackend` (what the two screens need from the session, so their presenters are tested with a fake: `LoginScreenPresenter`, `NetworksScreenPresenter`), `ui/SecureWindow`'s `SecureWindowFlag`, `ProvisioningClient.probeWhoami`, `DefaultBridgeRegistry.forgetBridge`, `JoinOutcome.JoinedNotSeenYet`, `LoginScreenStep.ReconnectLost`. New tests: `NetworkLoginPresenterTest`, `NetworksListPresenterTest`, `SecureWindowFlagTest`, and regression tests in the existing test files.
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
6. **Leaving the login screen ends the login** on the bridge (`cancelLogin`), from the session scope so it finishes after the screen is gone. (This said before that a rotation starts a fresh login. It does not: `MainActivity` handles orientation and size changes itself, so the screen survives a rotation.)
7. **An address typed without a scheme is taken as https.**
8. **Previews in CI**: Element's `tests/uitests` scans only `io.element.android`, so Stonechat has its own small Paparazzi module. Builders cannot download artifacts, so the job pushes the images to the branch `ci-previews/MNN`, and the builder copies them into the pull request.
9. **Smoke login check uses the smoker** ("Connect another account") instead of a third rig user, which would cost another sign-in and identity reset on the emulator.
10. **Size**: about 2,800 lines of production code with comments, more than the brief's estimate of 2,000. Kept in one pull request because the rules ask for one per milestone. The audit fixes add about 400.
11. **Audit fixes, the login loop**: at least 2 s between the starts of two waits, at most 60 waits per login, then "expired". A QR code changes every 20 s or more in practice, so the pause costs nothing; 60 waits cover about 3 minutes of fast answers or hours of long polls, longer than any QR login lasts.
12. **Audit fixes, ending the process**: one `finally` in `LoginRunner.run` ends the process for every way a run can stop without completing, instead of a shared "open process" field set from several places.
13. **Audit fixes, FLAG_SECURE**: a per-window count that clears the flag only when the last secure screen goes and the flag was not set before; also set again whenever the shown step changes, in case Element's handler cleared it at activity start. On from "starting" (the network round trip before the first code) so the window manager has it before a code is drawn.
14. **Audit fixes, refresh coalescing**: a call to `refresh()` or `refreshMemberships()` joins the running pass only if that pass started after the call; otherwise it waits for it and runs one more, shared by every caller that waited. This can cost one extra pass when the Networks screen opens during the startup refresh; it never answers a caller with data read before its change.
15. **Audit fixes, presenters over an interface**: the presenters' logic moved into internal classes over `NetworksBackend`, so tests need no `NetworksSession` (which needs a real `MatrixClient`, `SessionStore` and OkHttp). The DI-facing presenter classes only build them.
16. **Audit fixes, the left-room file cap**: `SmallJsonFile` takes a size cap; the left-room file's is what both sets full of 255-byte room IDs need (about 7.4 MiB). Typical files are a few hundred KiB at most.
17. **Smoke test, one restart for a stuck first run**: when `02_firstrun` fails, `run_on_emulator.sh` force-stops the app, starts it again and runs the flow once more (the session is saved by then). Runs 4, 6 and 10 failed there on Element's start-up freeze, which tapping "Wait" does not end. A second failure still fails the job, and both attempts are in the log.

## Problems and open questions for the Director

1. **A recreated screen restarts a login.** Rotation does not recreate the screen (see Decision 6), but a change `MainActivity` does not handle (language, font size, display size) or Android stopping the app does. Then a running login ends and a new one starts with a new code; a completed one now stays "connected". Fine for QR; for a pairing code the user would type the new code. Keep the login itself across recreation later?
2. **Account names on the Networks screen** are the bridge's login names, which are phone numbers for WhatsApp. That is the point of the row, but the screen can be seen over a shoulder. Hide part of the number?
3. **"Left elsewhere" rule.** A bridge room the app saw joined and later sees only invited is treated as left on another device and never re-joined. If a bridge ever kicks and re-invites a user by itself (for example after recreating a portal), that chat would stay out until the user accepts it by hand. Not seen with the rig bridge.
4. **Element's notification channels can make the app not respond at start** on a slow device: `DefaultNotificationChannels` reads preferences with `runBlocking` on the main thread (seen on the CI emulator in runs 4, 6 and twice in run 10). Upstream code. The smoke flows tap "Wait", but when the app stays stuck the flow still fails, so the smoke test is flaky: it passed in runs 5 and 7 and failed this way four times. A later milestone could give the emulator more memory or retry `02_firstrun` once after restarting the app. Worth watching on the owner's phone.
5. **The device logs name hosts** (`well-known example.org: HTTP 404`, `whoami localhost: HTTP 200`), as M3 decided. On a real install these are the user's server and bridge hosts in bug reports. Keep?
6. **Size**: about 2,800 lines of production code, over the brief's 2,000.
7. Previews show "+1 555 0100" as a sample account name (a fictional number).
8. **`FLAG_SECURE` and Element's PIN lock at app start** (Android 12 and older). If Android restores the app straight onto a login screen and the login screen comes up before Element's handler has read the PIN setting, the count records "not set before" and clears the PIN flag when the login screen goes. Element shows its lock screen first when a PIN is set, so the login screen should only come after it; not checked on a phone. A shared counter with Element's handler would close it, but that means editing Element's `LockScreenService`.
9. **A "connected" screen recreated after process death** shows "connected" (the flag is saved) but not the network's name until the registry has loaded; the generic title covers it.

## Owner's audit (Gemini Neon, 2026-12-07): fixes

The audit read the code at `19d13a2` and ran nothing (Maven Central answered 429). Each finding was checked against the code before it was fixed. Fixed in `f2d8803` to `8a41dcf`. Line numbers in the audit are as of `19d13a2`.

| # | Severity | Finding | Outcome |
|---|---|---|---|
| 1 | blocker | `LoginRunner` wait loop unbounded, no pause on fast answers | Fixed: 2 s minimum between waits, at most 60 waits, then expired and the process ended (Decision 11). Tests: tight loop, timeouts with pause. |
| 8 | blocker | `SecureWindow` clears Element's PIN-lock `FLAG_SECURE`; unsafe with two screens | Confirmed (`LockScreenService.handleSecureFlag`, API 24 to 32). Fixed: per-window count, clears only a flag it set (Decision 13). `SecureWindowFlagTest`. Open question 8. |
| 2 | should-fix | Process left open on unsupported step, timeouts, wait errors; NotFound cancelled again; `start()` order; no try/catch on cancel | Fixed: one `finally` ends the process (Decision 12); NotFound clears it; cancel call wrapped. Tests for each path, a separate cleanup scope, the screen scope cancelled first. |
| 3 | should-fix | Process death on "Sign in again" starts a second account | Fixed: new step `ReconnectLost` ("Start again from Networks"), nothing starts. Test. |
| 4 | should-fix | Login before discovery fails with RefusedRequest, flashes NoSupportedFlow | Fixed: refreshes first and shows "starting"; still not listed shows "can't reach" with Try again (which checks again). Tests. |
| 5 | should-fix | Rotation on "connected" starts a second login; empty flows mid-login hide the QR | Partly rejected: rotation does not recreate the screen (`MainActivity` `configChanges` includes orientation and screenSize). Fixed anyway for other recreations: "connected" kept with `rememberSaveable`. `NoSupportedFlow` only while idle. Tests. |
| 9 | should-fix | `FLAG_SECURE` set in the frame that first draws the code | Fixed: on from "starting" (Decision 13). Test for the step set. |
| 11 | should-fix | Unchecked typed URL in `DiscoveredBridges` during `whoami`; confirm not checked against the dialog | Fixed: `ProvisioningClient.probeWhoami` (https only, not listed), URL allowed only after it passes; presenter confirms only the shown URL, once. Tests. |
| 12 | should-fix | `NetworkLoginNode.Inputs.toString()` shows the login ID | Fixed: redacted. Test. |
| 14 | should-fix | Rooms the app joins are not remembered as joined | Fixed: joins the SDK has shown joined are remembered (`JoinOutcome.Joined`); a join it has not shown yet (`JoinedNotSeenYet`) waits for a later refresh, so it is never mistaken for a leave. Tests. |
| 15 | should-fix | `joinWithRetry` does not re-check "left" after a rate-limit wait | Fixed: checked before every attempt. Test (decline during a 30 s wait). |
| 17 | should-fix | A refresh asked during a running one gets that one's older answer | Fixed: joins only a pass that started after the call (Decision 14). Tests in the registry and startup. |
| 18 | should-fix | Removed manual bridge stays listed offline | Fixed: `forgetBridge`, also against a refresh already running. Tests. |
| 23 | should-fix | No presenter tests | Fixed: `NetworkLoginPresenterTest` (12 tests), `NetworksListPresenterTest` (12 tests), over `NetworksBackend` (Decision 15). |
| 24 | should-fix | Test gaps | Fixed: each gap listed has a test (separate cleanup scope; cookies and unknown steps; other wait errors; abandon while starting; row redaction of login ID, phone and URL; unknown login state; `nothing` with data and empty data; blank homeserver, no server name and cancellation in `ManualBridges`; `BANNED`; the joined cap; decline during a rate-limit wait; request during a refresh; cancelled result). |
| 6 | nit | Double tap pushes two login screens | Fixed: ignored while a login screen is on top. |
| 7 | nit | Empty network name in "connected" and the QR description; auto-start keyed on flow count | Fixed: generic strings; keyed on the single flow's id. |
| 10 | nit | Oversized QR data crashes ZXing | Fixed in `LoginRunner`: QR data over 2,953 characters fails as "not supported" and ends the process. Test. |
| 13 | nit | Raw login ID in list keys | Fixed: keys are a SHA-256 prefix; a login listed twice gives one row. Tests. |
| 16 | nit | Left-room file over the 4 MiB read cap with long IDs; wrong count in a log line | Fixed: per-file cap (Decision 16), the log prints the added count. Test with 30,000 255-byte IDs. |
| 19 | nit | Two provisioning clients per session | Fixed: one bridge client and one provisioning client, shared. |
| 20 | nit | `isRefreshing` shared by overlapping refreshes; `reachableThisRun` read twice | Fixed: a counter; read once under the lock when a pass starts. Test. |
| 21 | nit | Previews job: regex, token in argv, write permission | Fixed: `previews` read-only; new `publish-previews` job alone may write, runs no project code, token through `GIT_CONFIG_*` environment variables; regex `^m/([0-9]+(\.[0-9]+)?)-`. |
| 22 | nit | Run 7 not logged | Done in `5afd400`. |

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
5. Previews: add new Stonechat screens to a Paparazzi module like `features/networks/uitests`. The `previews` job renders them without write access and `publish-previews` pushes the images to `ci-previews/MNN`; copy them with `git fetch origin ci-previews/MNN && git checkout FETCH_HEAD -- stonechat/build-log/img/MNN`. The job renders only `features/networks` today; extend its Gradle command for new modules.
6. Smoke: `run_on_emulator.sh` forwards port 29320 with `adb reverse`. The invitee flow is now fatal.
7. The Settings entry is `PreferencesRootView`'s `onOpenNetworks`; navigation is `PreferencesFlowNode.NavTarget.Networks`.
8. PR #8 is open and must not be merged by a builder. The owner runs a follow-up audit (`antigravity/M04-fixes-audit-prompt.md` in the project files) and a fresh audit by another model (`antigravity/M04-audit-prompt.md`), then merges.
9. The login screens' logic is in `LoginScreenPresenter` and `NetworksScreenPresenter` over `NetworksBackend`; the DI presenters only build them. New login steps go in `LoginRunner` (M12 `user_input`, M15 `cookies`), keeping its one `finally` that ends the process.
10. Anything that sets `FLAG_SECURE` (M13's app-wide secure mode) should go through `SecureWindowFlag`, not the window directly.
