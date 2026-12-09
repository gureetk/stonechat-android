# M13 Settings, appearance, privacy and hiding

Status: in progress (M13a, Parts 1 to 4, CI running)
Date: 2026-12-09
Branch and pull request: `m/13a-settings`, [#18](https://github.com/gureetk/stonechat-android/pull/18) (M13a)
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
(in progress)
