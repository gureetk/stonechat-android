# M13 Settings, appearance, privacy and hiding

Status: done (M13a Parts 1 to 4; M13b Parts 5 to 9, with the M13b audit fixes)
Date: 2026-12-09
Branch and pull request: `m/13a-settings`, [#18](https://github.com/gureetk/stonechat-android/pull/18) (M13a); `m/13b-settings` (M13b, pull request below)
Upstream base: Element X v26.11.1, `stonechat` at `d9095185` (after M12)

## Result
M13a:
- The user picks Dark, Light or System default under Settings > Appearance. Dark stays the default for every install that never chose. The choice applies at once.
- The light theme uses a palette read from the light mockups (warm greys, coral `#C2412A`, outgoing bubble `#FFE3DC`), in every screen, Stonechat's and Element's.
- The same screen switches the launcher icon between Coral (default) and Graphite, with the mockup's warning.

## How it was verified
CI round 1 (commit `e9bf71cd`, run 48231006011):
- Build fdroid debug APK: green. Unit tests green: `features:appearance:impl` 15 of 15 (`AppearancePresenterTest` 6, `LauncherIconSwitcherTest` 9), `StonechatThemeMirrorTest` 6 of 6, Compound's palette tests (dark and the 7 new light ones) and `ThemeTest`, the preferences tests (`DefaultPreferencesEntryPointTest`, `PreferencesRootViewTest`, `PreferencesRootPresenterTest`), networks 432 (6 rig tests skipped there as always), inbox, messages.
- Splash check: `dark canvas: FF141415, light canvas: FFFAF8F7`, both splash colours equal.
- Previews rendered and published (220 images). Six dark images compared byte for byte with earlier milestones' (InboxView_Night_0 with M09, NetworksListView_Night_0 with M06, StonechatChatBubbles_Night_0 with M10, PaletteSheet_Night_0 with M06, NetworkLoginView_Night_0 with M12, StonechatWelcomeView_Night_0 with M09): all identical, so dark did not change.
- The previews showed a bug: the graphite tile drew the coral scheme's dark bird, because `generate.py`'s `foreground_xml` ignored its colour parameters. Fixed in round 2 (the legacy PNGs were already right).
- Smoke: every earlier flow passed (02_firstrun needed its usual restart). `13_appearance` passed: Light then back to Dark, then Graphite; the app closed when the alias switched, as the screen warns. The harness check printed `ca.gureet.stonechat.debug/io.element.android.x.LauncherGraphite` from `cmd package resolve-activity --brief` (the dumpsys fallback was not needed). `13b` failed: after the cold start, Element's "No distributors available" notification error dialog covered the app. Fixed in round 2 by dismissing it as the other flows do.

CI round 2 (commit `585b8550`): every job green. Build and the same unit tests green (appearance 15, mirror 6, networks 432 with 6 rig skips, inbox 91). Smoke: every flow passed for both users (02_firstrun needed its usual restart once for `invitee`). `13_appearance` passed; the alias check printed `ca.gureet.stonechat.debug/io.element.android.x.LauncherGraphite`; `13b_appearance_coral` passed; the check then printed `ca.gureet.stonechat.debug/io.element.android.x.LauncherCoral`. Screenshots 130 (Dark), 131 (Light) and 132 (Graphite) are in the run's smoke artifact.

Images in `img/M13a/` (126 files): every Day preview of the Stonechat screens (inbox and its rows, favourites, chips, requests, banners, search, row sheet, swipe; welcome; Choose your networks; Networks list; login screens; chat top bar, composer, bubbles; action sheet and backdrop), the theme gallery in Day (palette, text, controls, lists, dialog, chat sample), the Appearance screen in Day and Night (4 states), six dark images re-rendered and identical to earlier milestones (named above), and the icon renders `launcher-{coral,graphite}-{circle,square}.png` and `launcher-*-legacy-round-192px.png` (CairoSVG from `generate.py --previews-m13a`; Android itself did not render these).

Day images against the light mockups (by eye, from the mockups' source values):
- Main (inbox): canvas, rows, chips, avatars (`#F1EEEC` with `#1C1B1B`), unread time and count in coral, New chat coral with white: match. The search pill is the raised grey, the mockup draws it white.
- Chat: incoming bubble `#F1EEEC`, outgoing `#FFE3DC`, the top bar's "WhatsApp · 4 people", the composer hint: match.
- ChatActions: the sheet is white (level-1 canvas) over the tinted chat, "Sent on WhatsApp" in secondary text: match; the lifted message and floating reaction bar are not built (M11).
- Networks: rows and section titles match; "Signed out. Tap to reconnect." is Element's red where the mockup has amber `#8A5300` (open question below).
- PickNetworks, SignIn (welcome), LoginForm, LoginQR: canvas, coral Continue with white text, secondary text, the white QR card: match.
- Appearance: layout, sizes, tiles, tick and warning match; the tick badge is drawn on the tile's ring box, so it sits about 1 dp further in than the mockup.
- Empty, Settings: Settings is M13b; the empty inbox's coral line icons use `#D9533B` as drawn.
- Not drawn in either theme, so only "consistent with its neighbours" is claimed: Requests (Accept is the near-black primary button, as it is near-white in dark), the row sheet, search, banners, filter-empty.
- Previews shorter than the screen show Paparazzi's dark window below the content in Day (also in earlier milestones' Day images); that is the test harness, not the app.

First frame for a light user: the window and splash take the light canvas from `values/` (AppCompat applies the mirror's night mode before the activity starts), and the first Compose frame reads the mirror, so no dark frame is expected. Not seen on a device: the smoke screenshots are taken after the switch, not at a cold start in Light.

Not verified: anything on a phone; the light theme on Element's own screens (room details, member lists, lock screens) beyond what the palette gives them; the icon on a real launcher.

## Changes
New:
- `features/appearance/{api,impl,test}` (package `ca.gureet.stonechat.features.appearance`): `AppearanceEntryPoint`, `AppearanceNode`, `AppearancePresenter`, `AppearanceView` and its preview states, `icon/LauncherIcon`, `icon/LauncherIconSwitcher` (with the `LauncherComponents` seam and the Android one), `icon/LauncherIconStore`, `icon/LauncherIconController`, `icon/LauncherIconInitializer` (an androidx.startup initializer declared in the module's own manifest), Stonechat strings, and `FakeAppearanceEntryPoint`. Tests: `LauncherIconSwitcherTest` (9), `AppearancePresenterTest` (6).
- `libraries/designsystem/src/main/kotlin/ca/gureet/stonechat/designsystem/StonechatThemeMirror.kt`: the default theme (Dark), `withStonechatDefaultTheme()`, and the SharedPreferences mirror `stonechat_theme_mirror` (key `theme`, the `Theme` name). Test: `StonechatThemeMirrorTest` (6, Robolectric).
- Graphite icon resources in `appicon/stonechat`: `drawable/ic_launcher_graphite_{background,foreground}.xml`, `mipmap-anydpi-v26/ic_launcher_graphite{,_round}.xml` (sharing `ic_launcher_monochrome`), PNG mipmaps `ic_launcher_graphite{,_round}.png` for API 24 and 25. Written by `stonechat/icons/generate.py` (extended; the coral files it writes are byte-for-byte unchanged).
- Smoke flows `13_appearance.yaml` and `13b_appearance_coral.yaml`, and `check_launcher_alias` in `run_on_emulator.sh`.
- Palette: `StonechatStone` (light ramp), `StonechatCoralLight` (rebuilt from the mockups), `StonechatAmberLight`, `StonechatAliasesLight`, and `stonechatColorsLight` as a full copy of Compound's light colours. Light palette tests in `StonechatColorsTest` (7 new).
- Theme gallery: Day versions of the palette sheet (with the light ramp), the component sheets and the chat sample.
- Workflow: unit-test step for `features:appearance:impl` and the mirror test in `libraries:designsystem`; the splash check compares the dark splash with `StonechatGraphite.canvas` and the light one with `StonechatStone.canvas`.

Element files edited (ledger in `UPSTREAM.md`): `ElementThemeApp.kt`, `ElementXApplication.kt`, `colors.xml`, `AndroidManifest.xml`, `PreferencesRootView.kt`, `PreferencesRootNode.kt`, `PreferencesFlowNode.kt`, `features/preferences/impl/build.gradle.kts`, `DefaultPreferencesEntryPointTest.kt`, `ColorAliases.kt` (light side), `MaterialColorSchemeLight.kt`, and the new Stonechat files `StonechatColors.kt` (compound) and `StonechatThemeMirror.kt` (designsystem). `themes.xml` is back to Element's own file and left the ledger.

## Decisions
1. **`themes.xml` restored to Element's file** instead of a DayNight parent. Element's `values/themes.xml` (light parent) with its `values-night/themes.xml` (dark parent) is a DayNight pair already: AppCompat applies the night mode from the mirror to `MainActivity` (an AppCompat activity through Appyx's `NodeActivity`), so the window and splash follow the choice. One fewer Element edit.
2. **The first Compose frame takes the mirror**, not `Theme.Dark` as the brief wrote. The mirror is already read in `Application.onCreate`, so a light user sees no dark frame. Dark users see no change.
3. **Element's theme dropdown stays hidden** (`showThemeChoice = false` kept); an Appearance row takes its place in the same section. Showing both would offer the theme twice.
4. **The icon choice is stored in SharedPreferences** (`stonechat_appearance`, key `launcher_icon`), not a DataStore, because the start-up check reads it synchronously. The check runs from an androidx.startup initializer merged from the appearance module's manifest, so `MainActivity` and the Application are not edited for it.
5. **Order of a switch:** stored first, then the new alias enabled, then the old one disabled (`DONT_KILL_APP`). A failure half way leaves both icons, never none; the start-up check finishes it.
6. **The share-target shortcuts meta-data** is on both aliases (and still on `MainActivity`, unchanged), because Android reads `android.app.shortcuts` from the launcher activity, which is now an alias.
7. **Light palette tokens the mockups do not cover:** the ramp steps between the drawn greys are interpolated (gray100, 200, 500 to 800, 1000 to 1300); `bgCanvasDefaultLevel1`, `textOnSolidPrimary` and `iconOnSolidPrimary` are white (the mockups' sheets and button text); `iconAccentTertiary` is the mockups' line-icon coral `#D9533B`; the avatar pair is `#F1EEEC` on `#1C1B1B` (as drawn). Success, critical and info stay Element's (as in dark). The two greens of the brief's table are a network badge (`#1F7A44`) and an accent option of the design tool (`#1E7A4C`), not a success colour, so no green token was changed.
8. **Contrast exception:** the mockups' coral `#C2412A` reaches 4.45 to 1 on the raised surface `#F1EEEC` (4.86 on the canvas, 5.14 on white). It is kept because it is the mockup value; the test allows 4.4 for that one pair, as M6 did for one pair in dark.
9. **Light warning colour** is the Light-Networks amber `#8A5300` (`textWarningPrimary`, `iconWarningPrimary`).
10. **Smoke order:** `13_appearance` switches to Graphite last, because Android can close the app when the alias it was started from is disabled; `13b` reopens the app through the launcher before switching back.

## Problems and open questions for the Director
- The Networks "Signed out" line still uses Element's red (`textCriticalPrimary`) where both mockups draw amber. Changing it would change dark too, which the brief keeps out of M13a. One token in `NetworksListView` if wanted.
- The inbox search pill is the raised grey in Day (`#F1EEEC`); `Light-Main` draws it white. It uses the same token as dark (`#222224` there).

## For the next hand test
1. Settings > Appearance > Theme > Light: the whole app turns light at once; close and reopen the app: it starts light, with no dark flash.
2. Theme > System default, then switch the phone between light and dark mode: the app follows.
3. App icon > Graphite: the launcher shows the graphite icon (some launchers take a while; a home-screen shortcut may disappear; the app may close). Back to Coral.
4. With themed icons turned on, both icons look the same.

## Handoff
1. M13b starts from here: same log file, new branch `m/13b-settings` (the preview publisher puts images in `img/M13b`).
2. The Appearance row is in Element's `PreferencesRootView` (`onOpenAppearance`, tag `stonechat-settings-appearance`) and opened through `PreferencesRootNode.Callback.navigateToAppearance()` and `PreferencesFlowNode.NavTarget.Appearance`. M13b's Settings root must keep a row that calls `navigateToAppearance()`; its second line can read the theme with `withStonechatDefaultTheme()` and the icon with `LauncherIconController.stored()`.
3. Module `features/appearance/{api,impl,test}`: `AppearanceEntryPoint` (bound in SessionScope), `FakeAppearanceEntryPoint`.
4. Theme: Element's `AppPreferencesStore` theme string; nothing stored means Dark. The mirror is `StonechatThemeMirror` in `libraries/designsystem` (`ca.gureet.stonechat.designsystem`), SharedPreferences file `stonechat_theme_mirror`, key `theme`.
5. Icon: SharedPreferences `stonechat_appearance`, key `launcher_icon`; aliases `io.element.android.x.LauncherCoral` / `LauncherGraphite`; start-up check `LauncherIconInitializer` (androidx.startup, from the appearance module's manifest).
6. Light palette: `StonechatColors.kt` in `libraries/compound` (`StonechatStone`, `StonechatCoralLight`, `StonechatAmberLight`, `StonechatAliasesLight`, `stonechatColorsLight`). The splash check reads `val canvas` inside `object StonechatGraphite` and `object StonechatStone`.
7. Smoke: `13_appearance` and `13b_appearance_coral` run last for `smoker`, joined by `&&` with `check_launcher_alias` in `run_on_emulator.sh`. New smoker flows for M13b go before `13_appearance` (switching the icon closes the app), or after `13b`, which leaves the app open on Appearance with Coral.
8. A cold start on the emulator shows Element's "No distributors available" notification dialog; flows that start the app dismiss `dialog-positive`.
9. `AppearanceStateProvider` states 0 to 3 are M13a's; add new ones at the end.

---

# M13b: Settings root, Privacy and security, app lock, hiding

Status: ready for audit, waiting for the owner (CI green on round 3; not merged, no audit started)
Date: 2026-12-09
Branch and pull request: `m/13b-settings`, [#19](https://github.com/gureetk/stonechat-android/pull/19) (draft, audit hold)
Upstream base: `stonechat` at `9a6e6b66` (after M13a, PR 18)

## M13b inventory (Part 8)

Every Settings row and every room, composer and new-chat entry point that Element offers, with what Stonechat does. "Root" means Stonechat's Settings root does not draw it (no Element edit); "edit" means a marked line reading `StonechatHidden` (`libraries/core`, `ca.gureet.stonechat.core`) or the one named.

| Entry point | Decision | How | Reason |
|---|---|---|---|
| Settings: user card (edit profile) | keep | root | Mockup |
| Settings: user status (emoji status) | hide | root | Not in the mockup; a Matrix presence feature bridges do not carry |
| Settings: other accounts (multi-account) | hide | root | No multi-account in version 1 |
| Settings: Networks | keep | root | Mockup; second line from the registry |
| Settings: Notifications | keep | root | M14 builds on it |
| Settings: Appearance | keep | root | M13a |
| Settings: Media upload quality | keep | root | Useful on bridged media |
| Settings: Screen lock | moved | root | Now "App lock" under Privacy and security |
| Settings: Encryption (secure backup) | moved | root | Now "Verification and recovery" under Privacy and security, with Element's rule (shown once verified) |
| Settings: Moderation and safety (blocked users) | moved | root | Now "Blocked users and safety" under Privacy and security |
| Settings: Manage account and devices | moved | root | Under Privacy and security, only when the server has an account page (Element's rule) |
| Settings: Link new device (QR login) | hide | root | Needs the homeserver's OIDC support; not in version 1 |
| Settings: Report a problem | hide | root, and config | No bug-report service (`BUG_REPORT_APP_NAME` is null, so Element's rageshake availability is false and the shake prompt and crash prompt never ask) |
| Settings: Delete account (deactivate) | hide | root | A server action nothing in Stonechat explains; it does not remove bridge data |
| Settings: Location sharing | hide | root | Bridges do not carry it |
| Settings: Analytics | hide | root | No telemetry service |
| Settings: Labs | hide | root | Element's experiments |
| Settings: About | keep | root | Mockup |
| Settings: Developer options | keep behind eight taps | root | As Element: eight taps on the version line, then a row |
| Settings: Sign out | keep | root | Element's sign-out flow |
| Analytics opt-in prompt (first run) | hide | edit `plugins/.../ModulesConfig.kt` | No keys, so the no-op analytics service, which never asks |
| Composer: Location | hide | edit `AttachmentsBottomSheet.kt` | Bridges do not carry it (a server's map config could otherwise turn it on) |
| Composer: Poll | hide | edit `AttachmentsBottomSheet.kt` | Bridges do not carry polls; polls others send still show |
| Composer: camera, gallery, files, text formatting | keep | | Used on bridged chats |
| Room: call button, room details call, user profile call (Element Call) | hide | edit `DefaultSessionEnterpriseService.kt` (FOSS) | Matrix-native only, no service configured |
| Room details: roles and permissions, aliases, knock requests, polls history, notifications, security and privacy | keep | | Reachable from room details; used by Matrix rooms |
| Threads | keep as Element has it | | Feature flag, off by default |
| New chat: Start a chat with a user | keep | | "Start a Matrix chat" |
| New chat: Create room | hide | edit `StartChatView.kt` | Bridged chats are made on their own network |
| New chat: Browse public rooms (room directory) | hide | edit `StartChatView.kt` | Matrix-native |
| New chat: Join room by address | keep | | A Matrix room by its address is still a Matrix chat; no reason given to hide it (the brief names only create and browse) |
| New chat: Invite friends to Stonechat | keep | | Shares a link to the app |
| Spaces tab, create space, space screens from the home screen | hidden already | M5 | The inbox replaced Element's home screen; Element's room list filter (`NonSpace`) keeps joined spaces off the list |
| Space invites under Requests | later | | Accepting one opens Element's space screen; rare, the Director may want them hidden from Requests |

Element hiding edits: 6 (two in `StartChatView.kt`, two in `AttachmentsBottomSheet.kt`, one in the FOSS enterprise service, one in `ModulesConfig.kt`), within the brief's twelve.

## M13b result

Settings opens Stonechat's own root (mockup rows, Element's sign-out). Privacy and security is a new screen with verification and recovery, App lock (Element's PIN screens), Auto-lock, Hide in recents (on by default), Blocked users and safety, and Manage account. Element's lock service follows Stonechat's auto-lock timer, which counts deep sleep. Hide in recents sets FLAG_SECURE on the main window from the first frame. Six marked edits hide create room, room directory, location, polls, Element Call and the analytics prompt.

## M13b verification

CI round 1 (commit `8eebd36f`, runs 48248911421 and 48248911323; `238dbce0`'s runs were cancelled by that push):
- Build fdroid debug APK: green. Splash check: `dark canvas: FF141415, light canvas: FFFAF8F7`, both splash colours equal.
- Unit tests green: privacy 23 of 23 (`AutoLockTimerTest` 12, `PrivacyPresenterTest` 6, `PrivacySettingsStoreTest` 2, `StonechatPrivacyGateTest` 3); lockscreen 12 of 12 (`StonechatAutoLockServiceTest` 9, Element's `DefaultLockScreenServiceTest` 3); stonechatui `SecureWindowFlagTest` 10 of 10 (moved from networks, with the `SecureWindowSwitch` cases); preferences 8 of 8 (`StonechatSettingsPresenterTest` 2, `StonechatSettingsRootViewTest` 6) and `DefaultPreferencesEntryPointTest`; FOSS `DefaultSessionEnterpriseServiceTest` 1 of 1; networks 428 (6 rig tests skipped there as always; 6 fewer than M13a's 432 + 2 new `DefaultNetworksSummaryTest` because the secure-window tests moved out); appearance 15, theme mirror 6, inbox 91, messages, Compound.
- Rig test: green. Previews rendered and published (276 images to `ci-previews/M13b`).
- Smoke: failed in `02_firstrun` for `smoker`. The first try met the known start-up freeze ("Stonechat dbg isn't responding"). The retry reached "Choose your networks" and then failed on `takeScreenshot`: Maestro's screenshot call ends in `io.grpc.StatusRuntimeException: UNKNOWN` while the window carries FLAG_SECURE, which "Hide content in recent apps" sets by default. The earlier plan assumed black screenshots, not an error. Taps, text input and screen dumps work with the flag on (`01_signin` passed with it).
- Fix for round 2 (harness only, no app change): `check_secure_flag on` right after `01_signin` (the default, on a fresh install); then `hide_in_recents_off` writes the switch's DataStore file as off through `run-as` and restarts the app, for both users, so every flow with screenshots runs with the switch off; `14_privacy` ends by turning the switch on through the screen (harness checks on), `14b` turns it off (harness checks off) without a screenshot or `waitForAnimationToEnd` while it is on; `15_app_lock` takes `142-PrivacyHideOff` first. `check_secure_flag` now reads up to ten times a second apart.

CI round 2 (commit `355d3970`, run 48252761287): build, unit tests, rig and previews green again. Smoke: `01_signin` passed and `check_secure_flag on` printed `fl=DIM_BEHIND SECURE SPLIT_TOUCH HARDWARE_ACCELERATED` for the main window (the default works on a fresh install). Then `hide_in_recents_off` waited 180 s in vain: after sign-in Element's "No distributors available" error dialog covered the app, and the wait did not list it. Round 3 adds it to the wait (the session is saved once that dialog shows; `02_firstrun` dismisses it after the restart, as before).

CI round 3 (commit `1d47603a`, runs 48256724503 and 48256724610): **every job green.** Build, the same unit tests (privacy 23, lockscreen 12, stonechatui 10, preferences 8, enterprise 1, networks 428 with 6 rig skips, appearance 15, mirror 6, inbox 91), splash check, rig, previews and publish. Smoke, `smoker`: 01, then `check_secure_flag on` (`fl=DIM_BEHIND SECURE SPLIT_TOUCH HARDWARE_ACCELERATED`: the first window the check found was the "No distributors" dialog over MainActivity, which inherits the flag; the main window itself is read in the 14 and 14b checks), `hide_in_recents_off` (file written, 23 bytes; flag then off), 02 (first try, no freeze), 03, 04, 06, 07, 08, 09, 10, 12, 11, 13 (alias check `LauncherGraphite`), 13b (alias check `LauncherCoral`), `14_privacy` then `check_secure_flag on` on the main window (`fl=LAYOUT_IN_SCREEN SECURE LAYOUT_INSET_DECOR ...`), `14b` then `off` (`fl=LAYOUT_IN_SCREEN LAYOUT_INSET_DECOR ...`), `15_app_lock` (PIN set, auto-lock Immediately, Home and back: the unlock screen with "Forgot PIN?", screenshot `150-AppLocked`, PIN entered, PIN removed, row "Off"). `invitee`: 01, `hide_in_recents_off`, 02, 05 passed. Result: exit 0. Screenshots 140, 141, 142, 150, 151 are in the run's smoke artifact.

Images in `img/M13b/` (56 files, Day and Night): `StonechatSettingsRootView` 0 to 3, `PrivacyView` 0 to 3, Element's lock screens through Stonechat's previews in `features/lockscreen/impl` (`StonechatPinUnlock` 0 to 10, `StonechatSetupPin` 0 to 4, `StonechatSetupBiometric` 0, `StonechatLockScreenSettings` 0 to 2). The other 220 renders are earlier milestones' screens.

Not verified: anything on a phone; the recent-apps thumbnail (FLAG_SECURE is checked in `dumpsys window`, not by looking at recents); biometric unlock (the emulator has no fingerprint); the auto-lock after a real deep sleep (unit tests with a fake clock only); the cold-start splash gate by eye.

## M13b changes

- New modules `features/privacy/api`, `impl`, `test`.
- `SecureWindow.kt` and its test moved from `features/networks/impl` to `libraries/stonechatui` (`securewindow` package), plus `SecureWindowSwitch`.
- Settings root in `features/preferences/impl`, package `ca.gureet.stonechat.features.settings`.
- `NetworksSummary` (networks api, impl), `LauncherIconSummary` (appearance api, impl), `StonechatHidden` (`libraries/core`).
- Workflow: a unit-test step for privacy, lockscreen (Stonechat tests and `DefaultLockScreenServiceTest`), stonechatui, preferences (Stonechat tests) and the FOSS enterprise service test; uitests now cover preferences, privacy and lockscreen previews.
- Smoke flows 14, 14b, 15; flows 06, 11, 12 open Networks by the new row's id; harness `check_secure_flag`.
- Element files edited: `MainActivity.kt`, `DefaultLockScreenService.kt` and its test, `lockscreen/impl/build.gradle.kts`, `PreferencesRootNode.kt`, `PreferencesFlowNode.kt`, `preferences/impl/build.gradle.kts`, `DefaultPreferencesEntryPointTest.kt`, `StartChatView.kt`, `AttachmentsBottomSheet.kt`, `DefaultSessionEnterpriseService.kt` (FOSS) and its test, `plugins/src/main/kotlin/ModulesConfig.kt`. All in the ledger.

## M13b decisions

- The Settings root lives in preferences impl, because it needs `PreferencesRootState`; Element's view is no longer called.
- Sign out is drawn destructive, as the brief says; the mockup draws it neutral. The mockup's "Chats" row is not built (nothing behind it yet).
- Privacy row's "This device is verified" uses `showSecureBackup`, which is true until the verification state is known.
- Element's PIN setup already says a forgotten PIN signs you out, so that screen is not edited; Privacy shows "Three wrong PINs sign you out."
- `LockScreenConfig.gracePeriod` is now unused; it equals the two-minute default and its binding was left alone.
- The splash gate gives up after 5 s with a warning, so a stuck lock service cannot keep the splash forever.
- Hide in recents makes smoke screenshots black while on, so the harness checks the flag with `dumpsys` and 14b turns it off before later flows.
- "Blocked users" opens Element's Moderation and safety screen, labelled "Blocked users and safety".
- Join by address and Invite friends stay; space invites under Requests stay (see inventory).

## M13b open questions for the Director

- Smoke runs every screenshot flow with "Hide content in recent apps" stored as off by the harness (Maestro cannot screenshot a secure window). The default (on) is checked once right after sign-in, and the switch is driven on and off through the screen in 14 and 14b.

- A return-from-background lock shows MainActivity's last frame until Element's PIN activity starts (Element behaviour). With hide in recents off this could flash content.
- The native call screen still calls Element's `handleSecureFlag` on its own window; calls are hidden, so it is unreachable.
- Space invites under Requests open Element's space screen.

## M13b for the next hand test

1. Settings: Stonechat's own list (Networks, Notifications, Appearance, Media upload quality, Privacy and security, About, Sign out in red); tap the version line eight times: Developer settings appears.
2. Privacy and security > App lock: set a PIN; the row says "On" and Auto-lock ("2 minutes") appears.
3. Auto-lock: the PIN is asked first, then the choices. Pick Immediately; leave the app and come back: the PIN screen shows, and no chat is visible or touchable before it. Open a notification while locked: still no chat before the PIN. Then try 1 minute, turn the screen off with the app open, and wait longer than a minute.
4. Recent apps: with no PIN, "Hide content in recent apps" on (the default) blanks the Stonechat card and refuses screenshots; off, both work. With a PIN set the switch shows on and cannot be changed.
5. New chat: no "Create room" or room directory; composer attachments: no Location or Poll; a room: no call button.

## Audit notes

- Diff range: `9a6e6b66..m/13b-settings` (PR 19).
- Element files edited (all in the ledger in `UPSTREAM.md`): `MainActivity.kt`, `DefaultLockScreenService.kt` and its test, `features/lockscreen/impl/build.gradle.kts`, `PreferencesRootNode.kt`, `PreferencesFlowNode.kt`, `features/preferences/impl/build.gradle.kts`, `DefaultPreferencesEntryPointTest.kt`, `StartChatView.kt`, `AttachmentsBottomSheet.kt`, `DefaultSessionEnterpriseService.kt` (FOSS) and its test, `plugins/src/main/kotlin/ModulesConfig.kt`; new Stonechat files inside Element modules: `StonechatLockScreenPreviews.kt`, the settings root under `features/preferences/impl/.../ca/gureet/stonechat/features/settings/`, `StonechatHidden.kt`.
- Questions from the brief:
  - Can the app be used, or its content read, while locked? Check: cold start, notification taps, share intents, deep links, `MainActivity` re-creation, the multi-window and picture-in-picture cases, the system file picker coming back, and the biometric prompt.
  - Does the auto-lock hold across deep sleep and a wall-clock change, and can the setting be changed to a weaker value without the PIN? Is the change itself protected while locked?
  - Does the PIN or the attempt counter leak (logs, saved state, backups, the encrypted storage's key handling), and what does "three wrong PINs" delete?
  - Can the hide-in-recents flag be cleared by another screen, by a configuration change or by process restart?
  - Does the Settings replacement skip any guard Element's root had (for example, showing sign-out or developer settings when it should not)?

## M13b audit fixes

Audit: `antigravity/M13b-audit-report-fable.md` (no blocker; S1 to S5 should-fix). The owner chose: S3, changing the auto-lock time needs the PIN; S4, with a PIN set "Hide content in recent apps" is forced on, as Element does. All five are fixed in this pull request. Nits N1 to N6 are left as written in the report.

- **S1, content visible while locked.** `MainActivity` draws `StonechatLockCover` (features/privacy) over all its content while the lock state is `Locked`: an opaque canvas that takes every touch and hides what is under it from accessibility. It covers the wait for the PIN activity on return, a notification tap or deep link that brings `MainActivity` over the PIN screen, and the split-screen case. The lock service keeps "a PIN exists" in a `StateFlow`, so the return decision no longer waits for the keystore. Test: `StonechatLockCoverTest` (cover drawn and touches blocked when locked; absent when not).
- **S2, deep-sleep gap.** `ElementXApplication.onCreate` registers `installStonechatAutoLockTracker()`: activity callbacks that stamp the departure (last activity stopped, not for a configuration change) and the return (first activity started) on `elapsedRealtime` at the moment they happen. They reach the lock service as `StonechatAutoLock.events`, a non-conflated flow, which replaces `AppForegroundStateService.isInForeground` (still started for Element's other users). So neither `ProcessLifecycleOwner`'s 700 ms delay nor a sleep inside it can hide a departure, and a return that cancels the delayed report is still seen. The background timer also subtracts the time already gone when the service handles the departure late. Tests: `AutoLockTimerTest` (events and stamped decisions, 2 new), `StonechatAutoLockServiceTest` (late handling after deep sleep, timer from the stamp, configuration change, moving between activities: 4 new).
- **S3, PIN for the auto-lock time.** Privacy and security is now a small flow (`PrivacyFlowNode`). Tapping Auto-lock opens Element's in-app PIN check (`PinUnlockNode`, as Element's lock settings open it, through a new `LockScreenEntryPoint.Target.Unlock`); the choice opens only after the PIN (or fingerprint, as Element allows there), once per pass. Test: `PrivacyPresenterTest` "the auto-lock choice opens only after the PIN".
- **S4, recents with a PIN.** The window holds FLAG_SECURE while the switch is on or a PIN is set (`isHiddenInRecents`). The switch shows on and disabled while a PIN is set, with "Always on while a PIN is set." Test: `PrivacyPresenterTest` S4 case. The PIN screen's own window (N2) is unchanged.
- **S5, cold start with a PIN.** `15_app_lock` now stops and starts the app with the PIN set, expects Element's unlock screen, enters the PIN and expects the app. It also enters the PIN before the auto-lock choice (S3) and no longer takes `150-AppLocked`, because the window is secure while a PIN is set (S4) and Maestro cannot screenshot it.
- Element files edited for the fixes (ledger updated): `ElementXApplication.kt`, `MainActivity.kt`, `DefaultLockScreenService.kt` (all already in the ledger), and new: `LockScreenEntryPoint.kt` (one enum entry), `DefaultLockScreenEntryPoint.kt` (one line), `LockScreenFlowNode.kt` (one target, about ten lines). The workflow also runs Element's `DefaultLockScreenEntryPointTest`.
- Verification: see "CI after the audit fixes" below.

### CI after the audit fixes

Round A1 (commit `603bad6c`, run 48426753240): build and previews failed in `:features:privacy:impl:compileDebugKotlin` only: the new `PrivacyFlowNode` uses `@Parcelize` and the module lacked the `kotlin-parcelize` plugin. Round A2 adds it.

Round A2 (commit `0d3c82fa`, run 48428555370): build, unit tests, previews and publish green. Smoke: every flow up to `15_app_lock` passed; in 15 the PIN was asked before the auto-lock choice (S3), the warm return locked and unlocked, and the cold start with the PIN showed Element's unlock screen and took the PIN (S5). It then failed waiting for the app because Element's "No distributors available" error dialog covered it after the cold start (the CI emulator has no push distributor; `02_firstrun` dismisses the same dialog). Round A3 dismisses it in 15 too (harness only). Unit tests in A2, all green: privacy 29 (`AutoLockTimerTest` 14, `PrivacyPresenterTest` 8, `StonechatLockCoverTest` 2, `PrivacySettingsStoreTest` 2, `StonechatPrivacyGateTest` 3); lockscreen 18 (`StonechatAutoLockServiceTest` 13, Element's `DefaultLockScreenEntryPointTest` 2 and `DefaultLockScreenServiceTest` 3); stonechatui 10. Previews: `PrivacyView` 1 and 3 (Day and Night) re-rendered from `ci-previews/M13b` at `0d3c82fa` and copied into `img/M13b/`: with a PIN the hide switch is drawn on and disabled with "Always on while a PIN is set."

Round A4 (commit `d8498332`, run 48433856059 and the rig run 48433856099; A3 at `ebe12938` was cancelled by that push): **every job green.** Build, the same unit tests as A2, splash check, rig, previews and publish. Smoke, `smoker`: 01 to 14b as before, then `15_app_lock`: PIN set, Auto-lock asked for the PIN before the choices, Immediately, Home and back: locked, PIN, app; stop and start with the PIN: Element's unlock screen, PIN, Element's "No distributors" dialog dismissed, app; PIN removed, row "Off", screenshot `151-AppLockOff`. `invitee`: 01, 02, 05 passed. Result: exit 0. The commit after A4 changes only this log and `BUILD_LOG.md`.

Not verified after the fixes: anything on a phone; the cover's timing by eye (a notification tap while locked, the return animation); the deep-sleep case on real hardware (unit tests with a fake clock only); biometric unlock in the new PIN step.

## M13b handoff

1. Branch `m/13b-settings`, PR 19 (draft) into `stonechat`, opened through the REST API. Code is complete for Parts 5 to 9.
2. CI green on round 3, then audited (Fable, no blocker). The owner approved fixing S1 to S5 with S3 = PIN for the auto-lock time and S4 = hiding forced on with a PIN; done, CI round A4 green (see "M13b audit fixes").
3. Merged after A4 by squash, as `M13b: Settings root, Privacy and security, app lock and hiding`. Nits N1 to N6 of the audit are open for the Director.
4. Preview images: round 1's M13b renders are in `img/M13b/` (56). Copy again only if a later round changes a Stonechat screen.
5. Smoke `02_firstrun` has a known flaky Element start-up freeze; re-run before blaming M13b.
6. `15_app_lock` types PIN 2580 and taps "Forgot PIN?" only as the lock-screen marker; check its keypad taps first if it fails.
7. Ledger in `stonechat/UPSTREAM.md` already lists every M13b edit (16 M13b mentions).
8. Then complete this section (status, verification) and add the BUILD_LOG.md index line.

