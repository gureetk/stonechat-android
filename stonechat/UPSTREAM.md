# Stonechat and upstream

Stonechat is a fork of [Element X Android](https://github.com/element-hq/element-x-android). This file records what Stonechat is based on, how it is built, and every Element file it edits.

## Base

| | |
|---|---|
| Upstream repository | `element-hq/element-x-android` (git remote `upstream`) |
| Fork | `gureetk/stonechat-android` (git remote `origin`) |
| Stonechat branch | `stonechat`, created from tag `v26.11.1` |
| Base tag | `v26.11.1`, commit `3a61e4fdcd2d0ec316d33bcaad753837152119e9` (2026-11-17) |
| Upstream branches in the fork | `develop` mirrors upstream. The fork has no `main`. Do not commit to either. |

## Build route

**Use GitHub Actions.** A local build in a Claude workspace does not work (see below).

- Workflow: `.github/workflows/stonechat-build.yml` ("Stonechat build").
- It runs on every push to `stonechat`, on every pull request into `stonechat`, and by hand from the Actions tab (Run workflow).
- Command it runs: `./gradlew :app:assembleFdroidDebug --stacktrace --no-configuration-cache`
- JDK 21 (Temurin). The runner's preinstalled Android SDK is used. Gradle fetches missing SDK parts itself.
- Build time: about 8 minutes for the Gradle step and 9½ minutes for the whole job, on the first run with an empty Gradle cache (2026-11-29, run 46232794656 on pull request #1). The Gradle cache is written only by runs on the default branch.
- Output, as two artifacts on the run's summary page:
  - `stonechat-fdroid-debug-universal` (about 216 MB): installs on any phone.
  - `stonechat-fdroid-debug-arm64-v8a` (about 113 MB): for 64-bit ARM phones (almost all current phones).
  - Artifacts are kept for 30 days. GitHub serves them as a zip containing the `.apk`.
- The debug app id ends in `.debug`, so it installs alongside a store copy of Element X.
- Checking a build from a builder chat: the Claude agent proxy blocks the Actions API, but the commit checks API works:
  `gh api repos/gureetk/stonechat-android/commits/<sha>/check-runs --jq '.check_runs[] | "\(.name) \(.status) \(.conclusion)"'`

### Why not locally

Tried in the M0 workspace on 2026-11-29 (2 CPUs, 7 GB RAM, Java 21 installed, Android SDK not installed).

- `settings.gradle.kts` takes three modules from JitPack only: `com.github.matrix-org:matrix-analytics-events` and `com.github.philburk:jsyn` (both needed by the app) and `com.github.jmartinesp:konsist` (tests).
- The agent proxy refuses JitPack: `curl https://www.jitpack.io/...` → `CONNECT tunnel failed, response 403`.
- Google Maven, the Gradle plugin portal, `services.gradle.org` and `repo1.maven.org` were reachable.
- Working around JitPack would mean changing dependency repositories, which is not allowed.

If a later workspace can reach JitPack, a local build would need the Android SDK (platform 37) installed and `ANDROID_HOME` set, then the same Gradle command. Expect it to be slow on 2 CPUs: Gradle is configured for 8 GB of heap.

## Clone and push

Commands a builder uses (the rules point here). No submodules (the enterprise one is private) and no Git LFS downloads:

```
GIT_LFS_SKIP_SMUDGE=1 git clone --branch stonechat --no-single-branch https://github.com/gureetk/stonechat-android
cd stonechat-android
git config user.name gureet && git config user.email noreply@git.gureet.ca
git checkout -b m/NN-slug
# ... commit with messages that start "MNN:" ...
GIT_LFS_SKIP_PUSH=1 git -c push.negotiate=true push -u origin m/NN-slug
```

In a Claude workspace the repository is attached with the `add_repo` tool first, and the clone is shallow (`--depth 1`). `push.negotiate=true` keeps a push from a shallow clone small. Open the pull request with `gh api repos/gureetk/stonechat-android/pulls -X POST --input body.json` (`gh pr create` is blocked).

## Test rig

`stonechat/testrig/` holds a throwaway homeserver and test bridge for later milestones, run by the workflow `.github/workflows/stonechat-testrig.yml` ("Stonechat test rig"). It does not touch the app build. See `stonechat/testrig/README.md`.

## Element's workflows

Element's 23 workflow files are not edited. They are disabled in the fork's Actions settings, by the owner, because a builder chat cannot change GitHub settings.

All 23 are disabled. 14 of them have no check on the repository name and would otherwise run in the fork; the other 9 would skip themselves but still log runs.

```
build  build_enterprise  fork-pr-notice  generate_github_pages  gradle-wrapper-update
maestro-local  nightly  nightlyReports  post-release  pr-checks  pull_request  quality
recordScreenshots  release  sonar  stale-issues  sync-enterprise-submodule  sync-localazy
sync-sas-strings  tests  triage-incoming  triage-labelled  validate-lfs
```

Disable by hand: Actions tab → the workflow → "…" → Disable workflow. Or, from a machine with `gh` signed in:

```
for w in build build_enterprise fork-pr-notice generate_github_pages gradle-wrapper-update maestro-local nightly nightlyReports post-release pr-checks pull_request quality recordScreenshots release sonar stale-issues sync-enterprise-submodule sync-localazy sync-sas-strings tests triage-incoming triage-labelled validate-lfs; do gh workflow disable "$w.yml" -R gureetk/stonechat-android; done
```

How GitHub shows them (checked through `gh api repos/gureetk/stonechat-android/actions/workflows`, which a builder chat can read):

- GitHub lists the workflows of the **default branch**. While `develop` was the default it listed 22, because `sonar.yml` was removed on `develop` after v26.11.1. It appears once `stonechat` is the default and must then be disabled too.
- Scheduled workflows show as `disabled_fork`: GitHub switches them off in forks by itself. The rest show as `disabled_manually` once the owner has disabled them.

**After every upstream merge**, compare `.github/workflows/` with the list above. A workflow file that Element added since the last merge is enabled by default in the fork. Ask the owner to disable it and add it to the list.

## How builders merge

Builders squash-merge their own pull request once CI is green, with the title `MNN: <title>`, and open pull requests through the REST API (`gh pr create` does not work).

## New files

Every new source or config file starts with:

```
Copyright (c) 2026 gureet

SPDX-License-Identifier: AGPL-3.0-only
Please see LICENSE files in the repository root for full details.
```

Use the comment syntax of the file type (`/* */` in Kotlin, `#` in YAML and Gradle properties). Use the current year for files created in later years. Markdown notes under `stonechat/` do not carry the header.

## Merge history

Upstream releases merged into `stonechat`, newest first.

| Date | Upstream tag | Pull request | Conflicts and notes |
|---|---|---|---|
| | | | |

## Ledger of edited Element files

Every Element file that Stonechat changes. Each edit in the file is marked with a `STONECHAT:` comment.

| Path | Reason | Milestone |
|---|---|---|
| `CLAUDE.md` | Load `stonechat/RULES.md` for every Claude chat, after Element's `AGENTS.md`. | M0 |
| `plugins/src/main/kotlin/config/BuildTimeConfig.kt` | Application ID, name, no Firebase, Element links off. | M1 |
| `settings.gradle.kts` | Include `:appicon:stonechat`. | M1 |
| `app/build.gradle.kts` | Use `projects.appicon.stonechat` instead of `appicon.element`. | M1 |
| `appconfig/src/main/kotlin/io/element/android/appconfig/ApplicationConfig.kt` | `PRODUCTION_APPLICATION_NAME` = "Stonechat". | M1 |
| `app/src/main/res/drawable/ic_notification.xml` (new file in an Element module) | Overrides `libraries/designsystem`'s notification icon by resource merging. | M1 |
| `app/src/main/res/values/stonechat_strings.xml` (new file in an Element module) | Overrides one English string that says "Element". | M1 |
| `README.md` | Rewritten for Stonechat: what it is, credit to Element X, license, how it is built. License line says AGPL-3.0-only. | Post-M1, M2 |
| `libraries/matrix/impl/src/main/kotlin/io/element/android/libraries/matrix/impl/auth/RustMatrixAuthenticationService.kt` | Password-login device name that other clients list: "Stonechat Android". | M2.5 |
| `features/login/impl/src/main/kotlin/io/element/android/features/login/impl/screens/qrcode/error/QrCodeErrorView.kt` | Preview app name "Stonechat". The runtime screen already uses the production name. | M2.5 |
| `appconfig/src/main/kotlin/io/element/android/appconfig/LearnMoreConfig.kt` | Learn-more links point to the Stonechat repository instead of element.io help pages. | M2.5 |
| `appnav/src/main/kotlin/io/element/android/appnav/LoggedInFlowNode.kt` | Starts the networks work for each session (`NetworksSessionStarter.start()` in `onCreate`): join bridge spaces, accept their chats, remember left chats. One constructor parameter and one call. M5: the injected `homeEntryPoint` is typed `InboxEntryPoint` (features/inbox), so Stonechat's inbox replaces Element's home screen; one import added, the `HomeEntryPoint.Callback` object and the `createNode` call unchanged. | M4, M5 |
| `features/preferences/impl/src/main/kotlin/io/element/android/features/preferences/impl/root/PreferencesRootView.kt` | "Networks" entry in Settings, after the first divider. New parameter `onOpenNetworks` with a default. M6: parameter `showThemeChoice` (default true) hides the Appearance row. M13a: parameter `onOpenAppearance` (default null); when set and the theme row is hidden, an "Appearance" row (tag `stonechat-settings-appearance`) opens Stonechat's Appearance screen. | M4, M6, M13a |
| `features/preferences/impl/src/main/kotlin/io/element/android/features/preferences/impl/root/PreferencesRootNode.kt` | `Callback.navigateToNetworks()` (with an empty default body) passed to the view. M6: passes `showThemeChoice = false`. M13a: `Callback.navigateToAppearance()` (empty default body) passed as `onOpenAppearance`; Element's theme dropdown stays hidden. M13b: the view call is replaced by Stonechat's `StonechatSettingsRootView` (same state and callbacks; Element's `PreferencesRootView` stays in the code, unused); a `StonechatSettingsPresenter` constructor parameter; `Callback.navigateToPrivacy(params)` with an empty default body. | M4, M6, M13a, M13b |
| `features/preferences/impl/src/main/kotlin/io/element/android/features/preferences/impl/PreferencesFlowNode.kt` | `NavTarget.Networks`, resolved with the injected `NetworksEntryPoint`. M13a: `NavTarget.Appearance`, resolved with the injected `AppearanceEntryPoint`. M13b: `NavTarget.Privacy(...)`, resolved with the injected `PrivacyEntryPoint`; its callback opens Element's secure backup, lock screen settings and moderation and safety targets. M14: `NavTarget.PushSetup`, resolved with the injected `PushEntryPoint`, pushed by the Notifications screen's new callback. | M4, M13a, M13b, M14 |
| `features/preferences/impl/build.gradle.kts` | Depends on `features:networks:api`; tests on `features:networks:test`. M13a: also `features:appearance:api`, tests on `features:appearance:test`. M13b: also `features:privacy:api`, tests on `features:privacy:test`. M14: also `features:push:api`, tests on `features:push:test`. | M4, M13a, M13b, M14 |
| `features/preferences/impl/src/test/kotlin/io/element/android/features/preferences/impl/DefaultPreferencesEntryPointTest.kt` | Passes `FakeNetworksEntryPoint` to the changed constructor. M13a: also `FakeAppearanceEntryPoint`. M13b: also `FakePrivacyEntryPoint`. M14: also `FakePushEntryPoint`. | M4, M13a, M13b, M14 |
| `libraries/compound/src/main/kotlin/ca/gureet/stonechat/compound/StonechatColors.kt` (new file in an Element module) | The Stonechat palette (graphite ramp, coral accent, dark and light `SemanticColors`). Lives in Compound because `ElementTheme` is there. The only file with Stonechat colour values. M13a: the light ramp `StonechatStone`, the light coral and amber, `StonechatAliasesLight`, and `stonechatColorsLight` as a full copy of Compound's light colours; `alwaysDark()` removed. | M6, M13a |
| `libraries/compound/src/main/kotlin/io/element/android/compound/theme/ElementTheme.kt` | Defaults of `compoundLight`, `compoundDark` and `LocalCompoundColors` are the Stonechat palettes. | M6 |
| `libraries/compound/src/main/kotlin/io/element/android/compound/colors/SemanticColorsLightDark.kt` | `default` is the Stonechat pair, so the running app takes it. | M6 |
| `libraries/designsystem/src/main/kotlin/io/element/android/libraries/designsystem/theme/ColorAliases.kt` | Dark values of the bubble, PIN digit and special-background aliases come from `StonechatAliases`. M13a: their light values come from `StonechatAliasesLight` (four lines and an import). | M6, M13a |
| `libraries/designsystem/src/main/kotlin/io/element/android/libraries/designsystem/theme/ElementThemeApp.kt` | M6 forced dark. M13a: the stored theme is used again, with Dark when nothing is stored (`withStonechatDefaultTheme()`); the first frame takes `StonechatThemeMirror.read()`, and each collected theme is written to the mirror. | M6, M13a |
| `libraries/compound/src/main/kotlin/io/element/android/compound/theme/MaterialColorSchemeDark.kt` | `surfaceTint`, `inverseSurface` (snackbars) and `scrim` named Element's blue-tinted grey steps; now the same Stonechat ramp steps. Three lines and an import. | M6 |
| `libraries/designsystem/src/main/kotlin/io/element/android/libraries/designsystem/text/AnnotatedStrings.kt` | `withColoredPeriod` used a hard-coded Element green; now `StonechatCoral.rest`. One line. | M6 |
| `libraries/matrixmedia/impl/src/main/kotlin/io/element/android/libraries/matrixmedia/impl/DefaultInitialsAvatarBitmapGenerator.kt` | Notification avatars use the Stonechat palettes (two lines and the imports). | M6 |
| `app/src/main/res/values/colors.xml` | M6: both splash colours were the dark canvas. M13a: dark splash `#FF141415` (`StonechatGraphite.canvas`), light splash `#FFFAF8F7` (`StonechatStone.canvas`); a CI step checks both against the palette file. | M6, M13a |
| `app/src/main/kotlin/io/element/android/x/ElementXApplication.kt` | M6 forced `MODE_NIGHT_YES`. M13a: `StonechatThemeMirror.applyAtStart(this)` early in `onCreate` sets the night mode from the user's choice (default Dark). M13b audit S2: `installStonechatAutoLockTracker()` (features/privacy) registers the activity callbacks that stamp departures and returns for the auto-lock. One line and an import. | M6, M13a, M13b |
| `libraries/compound/src/main/kotlin/io/element/android/compound/theme/MaterialColorSchemeLight.kt` | `surfaceTint`, `inverseSurface` and `scrim` named Element's blue-tinted light greys; now the same `StonechatStone` ramp steps. Three lines and an import. | M13a |
| `libraries/designsystem/src/main/kotlin/ca/gureet/stonechat/designsystem/StonechatThemeMirror.kt` (new file in an Element module) | The theme default (Dark) and the start-up SharedPreferences mirror of the theme choice. In designsystem because `ElementThemeApp` writes it and the app reads it; a test file sits beside it. | M13a |
| `app/src/main/AndroidManifest.xml` | The `MAIN`/`LAUNCHER` intent filter moved from `MainActivity` to two aliases, `.LauncherCoral` (enabled) and `.LauncherGraphite` (disabled), each with its icon and the share-target shortcuts meta-data. | M13a |
| `appconfig/src/main/kotlin/io/element/android/appconfig/NotificationConfig.kt` | Notification accent colour is coral `#FFFF8A73`. | M6 |
| `features/login/impl/src/main/kotlin/io/element/android/features/login/impl/screens/onboarding/OnBoardingView.kt` | The first account's welcome screen is Stonechat's (`StonechatWelcomeScaffold`); Element's `AddFirstAccountScaffold` stays, unused. One call and one import. New file `features/login/impl/src/main/kotlin/ca/gureet/stonechat/features/login/StonechatWelcomeScaffold.kt`. | M9 |
| `features/login/impl/build.gradle.kts` | Depends on `libraries:stonechatui`. | M9 |
| `features/messages/impl/src/main/kotlin/io/element/android/features/messages/impl/MessagesPresenter.kt` | Injects `RoomOrigins`, looks up the chat's network and puts a `ChatNetworkLabel` in the state. About ten lines. | M10 |
| `features/messages/impl/src/main/kotlin/io/element/android/features/messages/impl/MessagesState.kt` | New field `chatNetwork` (default null). | M10 |
| `features/messages/impl/src/main/kotlin/io/element/android/features/messages/impl/MessagesView.kt` | Passes the subtitle to the top bar and the hint to the composer. Two lines and two imports. | M10 |
| `features/messages/impl/src/main/kotlin/io/element/android/features/messages/impl/topbars/MessagesViewTopBar.kt` | Optional `subtitle` under the chat name (the name and subtitle sit in a Column). | M10 |
| `features/messages/impl/src/main/kotlin/io/element/android/features/messages/impl/messagecomposer/MessageComposerView.kt` | Optional `normalModeHint`, passed to `TextComposer`. | M10 |
| `libraries/textcomposer/impl/src/main/kotlin/io/element/android/libraries/textcomposer/TextComposer.kt` | Optional `normalModePlaceholder` replaces the empty-composer hint in the normal mode only. | M10 |
| `features/messages/impl/src/main/kotlin/io/element/android/features/messages/impl/timeline/components/MessageEventBubble.kt` | `BUBBLE_RADIUS` 12 dp to 16 dp. | M10 |
| `features/messages/impl/build.gradle.kts` | Depends on `features:networks:api`; tests on `features:networks:test`. | M10 |
| `features/messages/impl/src/test/kotlin/io/element/android/features/messages/impl/MessagesPresenterTest.kt` | The factory passes a `FakeRoomOrigins`; two tests added. | M10 |
| `features/messages/impl/src/main/kotlin/io/element/android/features/messages/impl/actionlist/ActionListView.kt` | The sheet's scrim is Stonechat's graphite tint; optional `networkName` adds a "Sent on WhatsApp" line under the sender. About fifteen lines. | M11 |
| `features/messages/impl/src/main/kotlin/io/element/android/features/messages/impl/MessagesView.kt` | The timeline is blurred while the action sheet shows; the chat's network name is passed to `ActionListView`. Two call sites and two imports. | M11 |
| `app/src/main/kotlin/io/element/android/x/MainActivity.kt` | M13b: `installStonechatPrivacy()` (features/privacy) after `bindings()`: the "Hide content in recent apps" holder of FLAG_SECURE and the splash gate; `installSplashScreen()` kept in a value to set the keep-on-screen condition; Element's `handleSecureFlag(this)` call removed (and its import). Four lines and an import. Audit S1: `StonechatLockCover(...)` drawn last in `MainContent`'s box, an opaque cover that takes every touch while locked. One line and an import. | M13b |
| `features/lockscreen/impl/src/main/kotlin/io/element/android/features/lockscreen/impl/DefaultLockScreenService.kt` | M13b: a `StonechatAutoLock` constructor parameter (features/privacy/api); the background timer waits for the user's auto-lock choice instead of `lockScreenConfig.gracePeriod`; on return the elapsed real time decides whether to lock; the start-up lock job reports its completion for the splash gate. About eight lines and an import. Audit S1 and S2: departures and returns now come from `StonechatAutoLock.events` (stamped by activity callbacks) instead of `AppForegroundStateService.isInForeground`, whose observation is still started; whether a PIN exists is kept in a `StateFlow` so the decision on return does not wait for the keystore. | M13b |
| `features/lockscreen/api/src/main/kotlin/io/element/android/features/lockscreen/api/LockScreenEntryPoint.kt` | M13b audit S3: `Target.Unlock`, the in-app PIN check alone (success reported as `Callback.onSetupDone`), for Stonechat's auto-lock choice. One entry. | M13b |
| `features/lockscreen/impl/src/main/kotlin/io/element/android/features/lockscreen/impl/DefaultLockScreenEntryPoint.kt` | M13b audit S3: maps `Target.Unlock` to `LockScreenFlowNode.NavTarget.Unlock`. One line. | M13b |
| `features/lockscreen/impl/src/main/kotlin/io/element/android/features/lockscreen/impl/LockScreenFlowNode.kt` | M13b audit S3: `NavTarget.Unlock`, resolved as Element's `PinUnlockNode` (in-app, as `LockScreenSettingsFlowNode` opens it) whose `onUnlock` calls the entry point callbacks' `onSetupDone`. About ten lines and an import. | M13b |
| `features/lockscreen/impl/build.gradle.kts` | M13b: depends on `features:privacy:api`; tests on `features:privacy:test`. | M13b |
| `features/lockscreen/impl/src/test/kotlin/io/element/android/features/lockscreen/impl/DefaultLockScreenServiceTest.kt` | M13b: passes an `AutoLockTimer` with fakes to the changed constructor. | M13b |
| `features/lockscreen/impl/src/main/kotlin/ca/gureet/stonechat/features/lockscreen/StonechatLockScreenPreviews.kt` (new file in an Element module) | M13b: Day and Night previews of Element's lock screens under Stonechat's package, for Stonechat's preview module. Tests beside it in `src/test/kotlin/ca/gureet/stonechat/features/lockscreen/`. | M13b |
| `features/preferences/impl/src/main/kotlin/ca/gureet/stonechat/features/settings/` (new files in an Element module) | M13b: Stonechat's Settings root (view, presenter, state, previews) and `res/values/stonechat_settings_strings.xml`; tests in `src/test/kotlin/ca/gureet/stonechat/features/settings/`. In this module because it takes Element's internal `PreferencesRootState`. | M13b |
| `features/startchat/impl/src/main/kotlin/io/element/android/features/startchat/impl/root/StartChatView.kt` | M13b hiding: "Create room" and the room directory items are behind `StonechatHidden` (`if (...) item {`). Two lines, two comments and an import. | M13b |
| `features/messages/impl/src/main/kotlin/io/element/android/features/messages/impl/messagecomposer/AttachmentsBottomSheet.kt` | M13b hiding: Location and Poll in the attachment sheet are behind `StonechatHidden`. Two lines, two comments and an import. | M13b |
| `features/enterprise/impl-foss/src/main/kotlin/io/element/android/features/enterprise/impl/DefaultSessionEnterpriseService.kt` | M13b hiding: `isElementCallAvailable()` returns false, which hides the room call button and the call entries of room details and user profiles. One line. | M13b |
| `features/enterprise/impl-foss/src/test/kotlin/io/element/android/features/enterprise/impl/DefaultSessionEnterpriseServiceTest.kt` | M13b: expects false. One line. | M13b |
| `appnav/src/main/kotlin/io/element/android/appnav/loggedin/LoggedInPresenter.kt` | M14: a `PushStatusRecorder` constructor parameter (features/push/api); the result of `ensurePusherIsRegistered`, and `AccountNotVerified` when the session is not verified, are recorded for the push status. `pusherRegistrationState` is kept (Element's tests read it). Two calls, a parameter and an import. M14 audit D2: one line skips the registration while `holdForDistributorChoice()` says the user has to choose between several push apps. | M14 |
| `appnav/src/main/kotlin/io/element/android/appnav/loggedin/LoggedInView.kt` | M14: Element's "No distributors available" error dialog is no longer drawn (the `when` and `getReason()` removed with their imports). The parameter `navigateToNotificationTroubleshoot` stays, unused, so `LoggedInNode` is not touched. | M14 |
| `appnav/src/test/kotlin/io/element/android/appnav/loggedin/LoggedInPresenterTest.kt` | M14: the factory passes a `FakePushStatusRecorder`; one test that the result is recorded, one that nothing is registered while a push app has to be chosen. | M14 |
| `appnav/build.gradle.kts` | M14: tests on `features:push:test`. | M14 |
| `libraries/pushproviders/unifiedpush/src/main/kotlin/io/element/android/libraries/pushproviders/unifiedpush/VectorUnifiedPushMessagingReceiver.kt` | M14: `onNewEndpoint` logs the endpoint's host only (it logged the whole endpoint, a secret), and asks the injected `StonechatOwnGatewayGuard` whether "Only use my own push server" refuses the gateway the resolver found; if so it reports the failure through `endpointRegistrationHandler` and stores nothing (the guard removes the earlier pusher, audit B1). About ten lines, a field and two imports. M14 audit N1: `onRegistrationFailed` and `onUnregistered` no longer log the instance (the client secret). | M14 |
| `libraries/pushproviders/unifiedpush/src/test/kotlin/io/element/android/libraries/pushproviders/unifiedpush/VectorUnifiedPushMessagingReceiverTest.kt` | M14: the factory sets the guard (switch off by default, earlier-pusher removal succeeding); one test of a refusal, which also checks the earlier pusher is removed. | M14 |
| `libraries/pushproviders/unifiedpush/src/main/kotlin/ca/gureet/stonechat/pushproviders/unifiedpush/StonechatOwnGateway.kt` (new file in an Element module) | M14: `StonechatOwnGatewayPolicy` (implemented by features/push), `StonechatOwnGatewayGuard`, the refusal exceptions, `StonechatEarlierPusherRemover` with its default (audit B1: unsets the earlier pusher through Element's `UnregisterUnifiedPushUseCase` without unregistering from the distributor) and `StonechatEndpointHost`. Beside the receiver so the provider module does not depend on a feature. Tests in `src/test/kotlin/ca/gureet/stonechat/pushproviders/unifiedpush/`. | M14 |
| `features/preferences/impl/src/main/kotlin/io/element/android/features/preferences/impl/notifications/NotificationSettingsView.kt` | M14: parameter `stonechatDeliveryCard` (a composable slot, default empty), drawn first in the page. | M14 |
| `features/preferences/impl/src/main/kotlin/io/element/android/features/preferences/impl/notifications/NotificationSettingsNode.kt` | M14: a `PushEntryPoint` constructor parameter whose `DeliveryCard` fills the slot; `Callback.navigateToStonechatPushSetup()` with an empty default body. | M14 |
| `libraries/network/src/main/kotlin/io/element/android/libraries/network/interceptors/DynamicHttpLoggingInterceptor.kt` | M14 audit S3: requests to a push gateway (`/_matrix/push/v1/notify`) are logged with headers only at debug level, because their body and answer carry the UnifiedPush endpoint. Two lines. | M14 |
| `plugins/src/main/kotlin/ModulesConfig.kt` | M13b hiding: every build turns analytics on only when PostHog or Sentry keys are configured, as Element does for enterprise builds. Stonechat has none, so it builds with `services:analytics:noop`: no analytics opt-in prompt. One condition and a constant. | M13b |
| `libraries/core/src/main/kotlin/ca/gureet/stonechat/core/StonechatHidden.kt` (new file in an Element module) | M13b: the switches of the hidden entry points, read by the edits above. | M13b |

M14's own code is in the new module `features/push/{api,impl,test}` (status, calculator, setup screen, Delivery card), `features/inbox` (the banner) and the Settings root of M13b; Element's `AndroidManifest.xml` was not edited (no `<queries>` entry was needed, see the M14 log).
M13a restored `app/src/main/res/values/themes.xml` to Element's own file (the light parent, with `values-night` dark): its M6 edit is gone, so it is no longer in the ledger. The Appearance screen and the icon switch are in the new module `features/appearance`; the graphite icon is in `appicon/stonechat`.
M15 (cookie login, web sign-in) edited no Element file: the web view screen, its isolation and the collector are in `features/networks` (package `ca.gureet.stonechat.features.networks.impl.login.web`); the only build change is `libs.androidx.webkit`, already in Element's version catalogue, added to `features/networks/impl/build.gradle.kts` (a Stonechat module). The rig has two sign-in pages and three smoke flows.
M12 (more login steps) edited no Element file: the forms, the runner and the error wording are all in `features/networks` (package `ca.gureet.stonechat.features.networks.impl`), plus two smoke flows. M7 (inbox badges and chips) edited no Element file: all of it is in `features/networks`, `features/inbox` and Stonechat's own scripts and workflows. M9 edited the two login files above; M10 edited the nine chat-screen files above, M11 two more (the action sheet and `MessagesView`) (new code is in `features/messages/impl` under `ca.gureet.stonechat.features.messages.chatlook`); the rest is in the new module `libraries/stonechatui`, `features/networks`, `features/inbox` and the smoke flows.

## Emulator smoke test

`stonechat/smoke/` and the job `smoke` in `stonechat-build.yml` (T1) install the debug APK on an emulator and sign in to the test rig. It edits no Element file. See `stonechat/smoke/README.md`.
