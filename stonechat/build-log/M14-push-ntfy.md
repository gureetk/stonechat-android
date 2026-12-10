# M14 Notifications through ntfy

Status: done, ready for audit, waiting for the owner (pull request not merged)
Date: 2026-12-10
Branch and pull request: `m/14-push-ntfy`, pull request 20 into `stonechat`
Upstream base: Element X v26.11.1 (unchanged); started on M13b's branch `m/13b-settings`, then rebased onto `stonechat` at `eea733f3` (M13b's squash merge)

## Result

Element's "No distributors available" error dialog is gone. Stonechat now works out one push status per account (not set up, setting up, delivered by an app such as ntfy through a named gateway, or a named problem) and shows it in three places:

- the inbox: a banner "Notifications are not set up" (or "Notifications are off", or "Your notification app is gone") with "Set up", after the recovery banners and before the calls and battery banners;
- Settings: the Notifications row's second line says "Delivered by ntfy (UnifiedPush)", "Not set up" or "Problem";
- Settings > Notifications: a Delivery card at the top with the status, the gateway by host name ("Through your own server, ntfy.example.org" or "Through the public gateway, matrix.gateway.unifiedpush.org"), "Send test notification", "Check again", "Set up" when not set up, and the switch "Only use my own push server".

"Set up notifications" (from the banner and the card) has four rows: Allow notifications (Android 13 and later), Install ntfy ("Get ntfy" opens ntfy's F-Droid page), Use your own server (information; "Open ntfy" starts the app), Send a test; then "Check again" and "Not now" (which removes the banner for good for that account).

The UnifiedPush receiver logs only the endpoint's host now, and "Only use my own push server" makes a registration fail with a named problem instead of falling back to the public gateway.

## How it was verified

CI rounds, workflow `stonechat-build.yml`:

1. Commit `83867cec`: the build job stopped while downloading the KSP Gradle plugin, before any code compiled; the previews job failed on M13b's `features/privacy/impl` (missing parcelize plugin), fixed on M13b's branch in `0d3c82fa`.
2. Commit `52f0dca7` (rebased onto `0d3c82fa`): the fdroid debug APK built; previews rendered and published; rig job green; emulator smoke green, including `16_push_status`. `:appnav:compileDebugUnitTestKotlin` failed: a second `LoggedInPresenter(...)` in `LoggedInPresenterTest` did not pass `pushStatusRecorder`.
3. Commit `14757658` (the one-line test fix): every job green. Fdroid debug APK built. Unit tests: `features/push` 19 passed (`PushStatusCalculatorTest` 17, `PushSetupStoreTest` 1, `FailureKindTest` 1); `libraries/pushproviders` 18 passed (`StonechatOwnGatewayGuardTest` 8, `VectorUnifiedPushMessagingReceiverTest` 10); `appnav` `LoggedInPresenterTest` 14 passed; `features/inbox` 93 passed (`InboxPresenterTest` 22, `InboxBannersTest` 4); preferences, networks (428, 6 rig tests skipped as before), privacy, lockscreen, appearance and the other existing steps passed with no failures. Smoke on the API 33 emulator: all 20 flows passed (`smoker` 01, 02, 03, 04, 06 to 10, 16, 11, 12, 13, 13b, 14, 14b, 15; `invitee` 01, 02, 05).
4. After rebasing onto `stonechat` (`eea733f3`) with this log and the images: see the pull request's checks for that head.

Images in `img/M14/` (52 files, Day and Night): `PushSetupView` 0 to 5, `PushDeliveryCardView` 0 to 6, `InboxBannerView` 0 to 7 (5 to 7 are the three push banners; 0 to 4 unchanged screens re-rendered), `StonechatSettingsRootView` 0 to 4 (4 shows the Notifications row's status line). They come from round 3 (`ci-previews/M14`). Not compared with a mockup: the brief has no mockup for these screens.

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

Element files edited (all in the ledger in `UPSTREAM.md`): `LoggedInPresenter.kt`, `LoggedInView.kt`, `LoggedInPresenterTest.kt`, `appnav/build.gradle.kts`, `VectorUnifiedPushMessagingReceiver.kt`, `VectorUnifiedPushMessagingReceiverTest.kt`, the new `StonechatOwnGateway.kt` in the unifiedpush module, `NotificationSettingsView.kt`, `NotificationSettingsNode.kt`, `PreferencesFlowNode.kt`, `features/preferences/impl/build.gradle.kts`, `DefaultPreferencesEntryPointTest.kt`.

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
- Element's receiver still logs `onRegistrationFailed for $instance` (the client secret) and `LoggedInPresenter` logs the registration exception with `Timber.e(it, ...)`; neither is the endpoint, but the audit should look at both.

## For the next hand test (H4, when there is a phone)

See "What the owner needs for H4" below first.

1. Install the debug APK; sign in; the inbox shows "Notifications are not set up" after any recovery banner.
2. Tap "Set up": the four rows. Allow notifications if asked. "Get ntfy" opens ntfy's F-Droid page; install ntfy, set its default server to your own, come back.
3. The status should move to "Setting up…" and then "Delivered by ntfy (UnifiedPush)"; Settings > Notifications shows "Through your own server, <your host>".
4. "Send test notification": "Arrived in … seconds".
5. Have someone send you a message in another chat with the app in the background and the screen off: a notification.
6. Restart the app; turn airplane mode on and off; the status should come back to Delivered.
7. Turn "Only use my own push server" on: it stays Delivered with your own server. (With a server that has no Matrix gateway it should say "Your push server has no Matrix gateway…".)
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
8. The pull request waits for the owner: no audit and no merge without their word.
