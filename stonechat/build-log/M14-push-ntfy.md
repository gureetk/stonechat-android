# M14 Notifications through ntfy

Status: done (audited; audit fixes applied)
Date: 2026-12-10
Branch and pull request: `m/14-push-ntfy`, pull request 20 into `stonechat`
Upstream base: Element X v26.11.1 (unchanged); started on M13b's branch `m/13b-settings`, then rebased onto `stonechat` at `eea733f3` (M13b's squash merge)

## Result

Element's "No distributors available" error dialog is gone. Stonechat now works out one push status per account (not set up, setting up, delivered by an app such as ntfy through a named gateway, or a named problem) and shows it in three places:

- the inbox: a banner "Notifications are not set up" (or "Notifications are off", or "Your notification app is gone") with "Set up", after the recovery banners and before the calls and battery banners;
- Settings: the Notifications row's second line says "Delivered by ntfy (UnifiedPush)", "Not set up" or "Problem";
- Settings > Notifications: a Delivery card at the top with the status, the gateway by host name ("Through ntfy.example.org", "Through ntfy.sh, ntfy's public server" or "Through the public gateway, matrix.gateway.unifiedpush.org"), "Send test notification", "Check again", "Set up" when not set up, and the switch "Never use the public gateway".

"Set up notifications" (from the banner and the card) has four rows: Allow notifications (Android 13 and later), Install ntfy ("Get ntfy" opens ntfy's F-Droid page), Use your own server (information; "Open ntfy" starts the app), Send a test; then "Check again" and "Not now" (which removes the banner for good for that account).

The UnifiedPush receiver logs only the endpoint's host now, and "Never use the public gateway" makes a registration fail with a named problem instead of falling back to the public gateway, and removes a pusher that already went through it. With several push apps installed and none chosen, the setup screen asks which one to use, and nothing is registered until the user picks one.

## How it was verified

CI rounds, workflow `stonechat-build.yml`:

1. Commit `83867cec`: the build job stopped while downloading the KSP Gradle plugin, before any code compiled; the previews job failed on M13b's `features/privacy/impl` (missing parcelize plugin), fixed on M13b's branch in `0d3c82fa`.
2. Commit `52f0dca7` (rebased onto `0d3c82fa`): the fdroid debug APK built; previews rendered and published; rig job green; emulator smoke green, including `16_push_status`. `:appnav:compileDebugUnitTestKotlin` failed: a second `LoggedInPresenter(...)` in `LoggedInPresenterTest` did not pass `pushStatusRecorder`.
3. Commit `14757658` (the one-line test fix): every job green. Fdroid debug APK built. Unit tests: `features/push` 19 passed (`PushStatusCalculatorTest` 17, `PushSetupStoreTest` 1, `FailureKindTest` 1); `libraries/pushproviders` 18 passed (`StonechatOwnGatewayGuardTest` 8, `VectorUnifiedPushMessagingReceiverTest` 10); `appnav` `LoggedInPresenterTest` 14 passed; `features/inbox` 93 passed (`InboxPresenterTest` 22, `InboxBannersTest` 4); preferences, networks (428, 6 rig tests skipped as before), privacy, lockscreen, appearance and the other existing steps passed with no failures. Smoke on the API 33 emulator: all 20 flows passed (`smoker` 01, 02, 03, 04, 06 to 10, 16, 11, 12, 13, 13b, 14, 14b, 15; `invitee` 01, 02, 05).
4. Commit `32bd4a89` (rebased onto `stonechat` at `eea733f3`, log and images): every job green.
5. Commit `9dc8f4cf` (audit fixes): APK built, previews rendered, rig green, push and unifiedpush tests passed; the new `LoggedInPresenterTest` case waited for a second state that, correctly, never comes. Fixed to check that none comes.
6. The head after that fix: see the pull request's checks.

Images in `img/M14/` (60 files, Day and Night): `PushSetupView` 0 to 7 (6 the push app chooser, 7 through ntfy.sh), `PushDeliveryCardView` 0 to 8 (7 through ntfy.sh, 8 earlier pusher not removed), `InboxBannerView` 0 to 7 (5 to 7 are the three push banners; 0 to 4 unchanged screens re-rendered), `StonechatSettingsRootView` 0 to 4 (4 shows the Notifications row's status line). They come from the audit-fix round (`ci-previews/M14` at 9dc8f4cf), re-rendered with the new switch name and gateway wording. Not compared with a mockup: the brief has no mockup for these screens.

Not verified: real delivery, the ntfy app itself, the permission dialog on a real phone, the gateway against a real ntfy server, the battery line, "Open ntfy" and "Get ntfy" on a phone. The ntfy-on-the-rig stretch was not tried (see Decisions).

## Part 0 findings (read at `fcffebd9`, M13b's head)

- **Visibility.** `UnifiedPushProvider`, `VectorUnifiedPushMessagingReceiver`, `UnifiedPushStore`, `UnifiedPushGatewayResolver` (and its result type), `UnifiedPushGatewayUrlResolver`, `DefaultPushGatewayHttpUrlProvider`, `EndpointRegistrationHandler` and `RegistrationResult` are all public. No read-only interface was needed: the status reads everything through Element's `PushService` and `PushProvider` (`getDistributors()`, `getCurrentDistributorValue()`, `getPushConfig()`, whose `Config` holds the gateway URL and the endpoint).
- **`DiagnosticPushHandler`** is a public `@SingleIn(AppScope) @Inject` class in `libraries/push/impl`. It is reachable from another module only by depending on that implementation module, which `features/push/impl` does (see Decisions).
- **Never registered.** `getPushGateway` and `getEndpoint` read SharedPreferences with a null default, so both are null for a session that never registered, and `getPushConfig` returns null.
- **Registering.** Element's `DefaultRegisterUnifiedPushUseCase` calls `UnifiedPush.saveDistributor(context, value)` before `UnifiedPush.register(...)` (connector 3.3.5), so the connector does not ask the user to pick a distributor: `ensurePusherIsRegistered` takes the first installed one (or the stored one). Then it waits up to 30 seconds for `onNewEndpoint`. What the ntfy app shows when Stonechat registers was not observed (no phone). ntfy's phone page says only: "To use ntfy as a distributor, simply select it in one of the supported apps. That's it." (docs.ntfy.sh/subscribe/phone/).
- **Package visibility.** "Open ntfy" uses `getLaunchIntentForPackage`. The distributor package is already visible to Stonechat, because `UnifiedPush.getDistributors()` lists it (the connector declares the distributor intent queries). No `<queries>` entry was added and `AndroidManifest.xml` is not edited. Not checked on a phone.
- **Install page.** The build machine's proxy refused both `f-droid.org` and `docs.ntfy.sh` (HTTP 403), so neither link was checked with a GET. The docs page, read through a web fetch tool, links F-Droid as `https://f-droid.org/en/packages/io.heckel.ntfy/`; "Get ntfy" opens that through Element's `openUrlInExternalApp`.

## Status inputs

`PushStatusCalculator.calculate(PushStatusInputs)`: verified (null while unknown), a registration running (also true until `LoggedInPresenter`'s first result of the run, so the inbox does not flash "not set up"), the readings (`permissionGranted`, `installedDistributors`, `storedDistributorValue`, `hasEndpoint`, `gateway` as Own or Public by host), the last registration failure as a kind (no message, no URL), and `onlyOwnGateway`. Order: not verified, setting up, stored distributor gone, last failure, not registered, public gateway while refused, permission off, Active. `PushStatusSession` (session scope) runs it again when the verification state, a registration result, the switch, or a refresh changes an input; refreshes come at each start to the foreground and when the setup screen or the card resumes.

## Changes

New modules:

- `features/push/api`: `PushStatus`, `GatewayKind`, `PushProblem`, `PushBanner`, `PushStatusService`, `PushStatusRecorder`, `PushEntryPoint` (the setup node and the `DeliveryCard` composable).
- `features/push/impl`: `PushStatusCalculator`, `PushStatusSession` (and its two session bindings), `PushSetupStore` (DataStore `stonechat_push`: `not_now_<session>`, `only_own_gateway_<session>`), `DefaultStonechatOwnGatewayPolicy`, `DefaultPushEntryPoint`; `setup/`: `PushSetupPresenter`, `PushSetupState`, `PushSetupView`, `PushDeliveryCardView`, `PushSetupNode`, `PushTester`, `DistributorBattery`, `PushUi` (texts, test tags, the two actions), `PushSetupStateProvider`; strings `stonechat_push_strings.xml`. Tests: `PushStatusCalculatorTest`, `PushSetupStoreTest`, `FailureKindTest`.
- `features/push/test`: `FakePushStatusService`, `FakePushStatusRecorder`, `FakePushEntryPoint`.

Stonechat's own files changed: `features/inbox/impl` (`InboxBanner` gains `PUSH_NOT_SET_UP`, `PUSH_NOTIFICATIONS_OFF`, `PUSH_DISTRIBUTOR_GONE` and `pick(pushBanner)`; presenter, view, flow node, banner texts, strings, `InboxBannersTest` (320 combinations), `InboxPresenterTest`), M13b's Settings root (presenter, state, row, preview state 4, strings, presenter test), `features/networks/uitests/build.gradle.kts`, the workflow (a "Unit tests of push through ntfy" step), the smoke flows `02_firstrun`, `03_home`, `05_invitee_auto_join`, the new `16_push_status`, `run_on_emulator.sh` and the smoke README.

Element files edited (all in the ledger in `UPSTREAM.md`): `DynamicHttpLoggingInterceptor.kt` (audit S3), `LoggedInPresenter.kt`, `LoggedInView.kt`, `LoggedInPresenterTest.kt`, `appnav/build.gradle.kts`, `VectorUnifiedPushMessagingReceiver.kt`, `VectorUnifiedPushMessagingReceiverTest.kt`, the new `StonechatOwnGateway.kt` in the unifiedpush module, `NotificationSettingsView.kt`, `NotificationSettingsNode.kt`, `PreferencesFlowNode.kt`, `features/preferences/impl/build.gradle.kts`, `DefaultPreferencesEntryPointTest.kt`.

## Audit fixes (after the Fable audit of 2026-12-10)

The audit report is outside the repo. The owner approved fixing all of it in this pull request, with these choices: rename the switch rather than make it strict (D1), ask the user when several distributors are installed (D2, changed from "prefer ntfy" after the owner pointed out that other UnifiedPush apps ask), and keep the endpoint out of debug logs (D3).

- **B1 (blocker).** When the guard refuses, it now removes the earlier pusher through `StonechatEarlierPusherRemover`: Element's `UnregisterUnifiedPushUseCase.unregister(client, secret, unregisterUnifiedPush = false)` unsets the homeserver pusher and clears the stored endpoint and gateway, without unregistering from the distributor. With nothing stored it only clears the store (Element's unregister would also unregister from the distributor in that case). If the unset fails, the status shows the new problem `EarlierPusherNotRemoved` ("…may still go through the public gateway…"); the next start or Check again refuses and tries again.
- **S1.** The gateway line names the host without "your own": "Through ntfy.example.org"; ntfy.sh is named "ntfy's public server". When registered through ntfy.sh, row 3 says how to move (set the default server in ntfy, delete Stonechat's subscription, Check again; the deleting part is from the auditor's memory and needs H4). Row 3's first text now says to set the server in ntfy before coming back. The switch is "Never use the public gateway", subtitle "Refuse the public UnifiedPush gateway. If your push server has no Matrix gateway of its own, notifications stop instead."
- **S2.** On an unreachable push server the guard keeps an earlier gateway only when it is on the same host as the new endpoint.
- **S3.** `DynamicHttpLoggingInterceptor` logs requests to `/_matrix/push/v1/notify` with headers only at debug level (marked Element edit).
- **D2.** `PushReadings.distributorChoices` is set when more than one distributor is installed and none is the session's current one. Then `PushStatusRecorder.holdForDistributorChoice()` makes `LoggedInPresenter` (one marked line) and Check again register nothing and record "choice needed" (status Not set up, so the inbox banner leads to the setup screen). The setup screen replaces "Install ntfy" with "Choose a notification app" and one button per app, ntfy first; a tap registers with Element's `registerWith`. Element's own picker under Notifications > Advanced still works.
- **Nits.** N1: the receiver no longer logs the client secret in `onRegistrationFailed` and `onUnregistered`. N5: the intro says "Only room and message IDs pass through it". Not done: N2 and N3 (Element's resolver, unchanged), N6 (DataStore keys after sign-out), N7 (the test reads any diagnostic push); listed under open questions.
- Tests added: `DefaultStonechatEarlierPusherRemoverTest` (4), guard tests for B1 and S2 (4), the receiver's refusal test checks the removal, `LoggedInPresenterTest` (no registration while choosing), calculator (2) and failure kinds (2). Previews added: setup 6 (choose between two apps) and 7 (through ntfy.sh), card 7 (through ntfy.sh) and 8 (earlier pusher not removed).

## Decisions

- **Foreground re-registration.** When the app comes to the foreground and the last registration found no distributor but one is installed now, the status runs `ensurePusherIsRegistered` by itself. The brief's decision 5 only asked for a check; without this, a user who installs ntfy and comes back would still see "Not set up" until they find "Check again".
- **"Not now" also hides the two problem banners** ("Notifications are off", "Your notification app is gone"), not only "not set up". The brief says "Not now" removes the banner for good; the three are one banner with three texts.
- **Network errors while registering again are ignored**, as Element's dialog ignored them; the last good status stays.
- **Two refusals, two problems.** The guard refuses `NoMatrixGateway` and `ErrorInvalidUrl` as `NoOwnGatewayException` (`PushProblem.NoOwnGateway`), and an `Error` with no earlier own gateway as `OwnGatewayUnreachableException` (`PushProblem.GatewayUnreachable`). An `Error` with an earlier own gateway keeps it, as Element does. Turning the switch on or off registers again at once.
- **The test button depends on `libraries:push:impl`** for `DiagnosticPushHandler`, rather than copying the loopback or counting pushes.
- **The Troubleshoot shortcut row is left out** of the card: Element's own "Troubleshoot notifications" row is on the same screen (the brief allows this).
- **No mockup**: the setup screen uses Element's preference page, plain rows with a tick or an empty circle, small outlined buttons, and the coral pill for "Check again", like the Networks login screens. The card is a rounded `bgSubtleSecondary` block.
- **The other flows' optional `dialog-positive` taps** (06, 08, 13, 13b, 14, 15) and the harness's wait text "No distributors available" are left: they are harmless when nothing is there. Only 02, 03 and 05 were changed as the brief asks.
- **Stretch not tried** (ntfy on the rig): the user is near a usage limit and the brief lists it first to cut.

## Problems and open questions for the Director

- Owner question (brief decision 10): no Play build and no embedded Firebase distributor, so people with Google services and no distributor app get no notifications.
- Owner question (brief decision 2): a first-run step instead of the banner would touch `DefaultFtueService.getNextStep` (a new step before or after `NotificationPermission`) and its flow node; not built.
- `LoggedInPresenter` logs the registration exception with `Timber.e(it, ...)`; it is not the endpoint. (The receiver's client secret logs were removed after the audit.)
- Audit nits left: Element's resolver logs a malformed endpoint at debug level and reads the whole response of an unbounded GET (N2, N3); the `stonechat_push` keys stay after sign-out (N6); the test result is satisfied by any diagnostic push (N7).

## For the next hand test (H4, when there is a phone)

See "What the owner needs for H4" below first.

1. Install the debug APK; sign in; the inbox shows "Notifications are not set up" after any recovery banner.
2. Tap "Set up": the four rows. Allow notifications if asked. "Get ntfy" opens ntfy's F-Droid page; install ntfy, open it once, set its default server to your own before coming back (Stonechat registers as soon as it is back in front).
3. The status should move to "Setting up…" and then "Delivered by ntfy (UnifiedPush)"; Settings > Notifications shows "Through <your host>". If it says "Through ntfy.sh, ntfy's public server", follow row 3's hint (delete Stonechat's subscription in ntfy, then Check again) and check it moves.
4. "Send test notification": "Arrived in … seconds".
5. Have someone send you a message in another chat with the app in the background and the screen off: a notification.
6. Restart the app; turn airplane mode on and off; the status should come back to Delivered.
7. Turn "Never use the public gateway" on: it stays Delivered with your own server. (With a server that has no Matrix gateway it should say "Your push server has no Matrix gateway…", and messages should stop arriving.)
7b. With a second UnifiedPush app installed and Stonechat signed in fresh: the setup screen asks "Choose a notification app"; nothing arrives until you pick one.
8. Uninstall ntfy: the inbox shows "Your notification app is gone".

## What the owner needs for H4 (checked against the ntfy docs on 2026-12-09)

Quoted from docs.ntfy.sh/config/ (read through a web fetch tool; the build machine could not reach the site):

- `base-url`: "the external URL of the ntfy server". Set it to the server's public https address.
- `behind-proxy`: "If you are running ntfy behind a proxy, you must set the `behind-proxy` flag."
- Anonymous write to UnifiedPush topics: "you should either allow anonymous write access for the entire prefix or explicitly per topic", with `ntfy access '*' 'up*' write-only`; "The topic names used by UnifiedPush all start with the `up*` prefix." `auth-default-access` "defines the default/fallback access if no access control entry is found" (set it to deny-all if everything else should be private).
- The page mentions Matrix push gateway requests only in the rate-limiting section ("a Matrix push gateway request to such a topic gets its pushkey rejected", for topics with no subscriber for 4 days); it does not document the gateway path itself. Not verified from the docs: that `/_matrix/push/v1/notify` is on by default.
- From docs.ntfy.sh/subscribe/phone/: "If desired, you can select your own selfhosted ntfy server to handle messages." The page does not say where the setting is or mention battery optimisation.

Not checked in the docs: whether Tuwunel and Synapse refuse a non-https pusher URL. Use https for the ntfy server in any case.

On the phone: ntfy installed with its default server set to your server (and, if your server requires login, a user that can read `up*` topics); Stonechat's notification permission granted; ntfy exempt from battery optimisation.

## Audit notes

Diff range: `eea733f3` (M13b's squash merge on `stonechat`) to the head of `m/14-push-ntfy`, that is the diff of pull request 20. Element files edited: the list under Changes.

Questions for the auditor (from the brief):

- Can an endpoint URL or topic ever reach a log, a status string, saved state, a crash report, a screenshot test or a preview? Check `onNewEndpoint`, `UnifiedPushStore`, `PushStatus`, the banner and `toString` of every new class.
- What does the resolver's GET do with a hostile endpoint (a private IP, `localhost`, a redirect, a very slow server, a very large response)? Is the response bounded?
- Does the `onlyOwnGateway` switch hold on every path that stores a gateway (a new endpoint, an `Error` with an earlier gateway, a re-registration at start-up, `registerWith` after changing distributor)?
- Can a second app on the phone claim to be a distributor, receive Stonechat's endpoint request and read or forge pushes? What does Stonechat show when more than one distributor is installed?
- What is visible in a notification while the app is locked (M13b's app lock)? Does a push start the app's process in a way that skips the lock?
- Does `DistributorRemoved` or a re-registration after reinstalling ntfy leave an old pusher on the homeserver?
- Element registers its pusher with `PushFormat.EVENT_ID_ONLY` (`RustPushersService.kt`), so only room and event IDs pass through ntfy and the gateway; check that this still holds.

## Handoff

1. The status is `PushStatusSession` (session scope, `features/push/impl`); everything else reads `PushStatusService`. All the logic is in `PushStatusCalculator`.
2. `LoggedInPresenter` still registers once per Verified; it hands the result to `PushStatusRecorder`. The dialog is gone; `ignoreRegistrationError` is unused.
3. The receiver's own-gateway check is `StonechatOwnGatewayGuard` in the unifiedpush module; the switch's value comes from `DefaultStonechatOwnGatewayPolicy` (features/push/impl) through the client secret.
4. Push choices are in DataStore `stonechat_push`, keys per session.
5. Inbox: `InboxBanner.PUSH_*` (entries 5 to 7, appended so earlier preview images keep their numbers); `InboxView.onSetUpPushClick`; `InboxFlowNode.NavTarget.PushSetup`.
6. Settings: the Delivery card is a slot in Element's `NotificationSettingsView`; `NotificationSettingsNode.Callback.navigateToStonechatPushSetup()` opens `PreferencesFlowNode.NavTarget.PushSetup`.
7. Smoke: `16_push_status` runs after `10_row_actions` for `smoker`; it closes the recovery banner and stores "Not now", so later flows see neither banner.
8. Audited by Fable on 2026-12-10; the fixes are under "Audit fixes". The switch's store key is still `only_own_gateway_<session>` and the API names still say "own gateway"; only the visible name changed.
9. Several distributors and none chosen: `PushReadings.distributorChoices` and `PushStatusRecorder.holdForDistributorChoice()`; the choice registers through `PushStatusSession.chooseDistributor`.
