# M06 Theme

Status: done (CI green; merge waits for the owner's permission)
Date: 2026-12-07
Branch and pull request: `m/06-theme`, [pull request 9](https://github.com/gureetk/stonechat-android/pull/9)
Upstream base: Element X v26.11.1, on `stonechat` at `eabf917` (M4 merged)

## Result

The whole app is graphite and coral, dark only. Compound's defaults (`ElementTheme`, `SemanticColorsLightDark.default`) now point at one new palette file, so Element's own screens (Settings, chat, composer, dialogs, sheets, first run) take the mockup surfaces, greys and the coral accent `#FF8A73` with no layout, shape or font change. Whatever the phone's setting, the app runs dark: the theme is forced in `ElementThemeApp`, the window and splash colours are the canvas `#141415`, the Settings Appearance row is hidden, and the notification accent is coral. A Night-only theme gallery and M4's networks screens are rendered by CI in the new palette.

## How it was verified

CI on the final code commit `4545dd58` (workflow run for pull request 9; the first round, on `9de9b99c`, failed on one test of mine and on an emulator download error, see below):

- **Build fdroid debug APK**: green. Includes the networks unit tests, the `DefaultPreferencesEntryPointTest` step, and the new steps: `StonechatColorsTest` (9 tests) with `ThemeTest`, and `PreferencesRootViewTest` with `PreferencesRootPresenterTest`; all green. The splash check printed `canvas: FF141415`, `splashscreen_bg_dark: FF141415`, `splashscreen_bg_light: FF141415`.
- **Render the networks previews** and **Publish the networks previews**: green. 40 images (the rest of the M4 set plus the gallery), pushed to `ci-previews/M06`.
- **Networks code against the rig**: green.
- **Emulator smoke test**: green. Flows 01_signin, 02_firstrun, 03_home, 04_spaces, 06_networks passed for the joined user and 01, 02, 05_invitee_auto_join for the invited user. `02_firstrun` failed once for each user and passed on the runner's one built-in retry (the start-up freeze M4 recorded); no flow changed.
- Round 1 failures: (1) `StonechatColorsTest` "success, critical and info tokens still equal Element's" included `gradientCriticalStop2` and `gradientInfoStop2`, which point at the canvas and so correctly follow the ramp; the test now skips tokens that point at a ramp step. (2) The smoke job could not download the emulator (`Premature EOF`), an infrastructure error before any flow ran; it passed on the next push.
- Did the dark-only change touch any Settings test? No. `PreferencesRootViewTest` clicks the Appearance row with the default `showThemeChoice = true`, and passed unchanged.
- Contrast numbers are checked in `StonechatColorsTest`. Only Element's unchanged `textCriticalPrimary` (`#FD3E3C`) falls short: 4.49 to 1 on `#222224` (`bgSubtleSecondary`, `bgCanvasDefaultLevel1`); 5.2 on the canvas. Recorded and left.

Images (in `stonechat/build-log/img/M06/`, Night only; the Day images use the unreviewed light palette and were not copied):

- `stonechat_PaletteSheet_Night_0.png`: every Stonechat colour with its token name and value.
- `stonechat_TextSheet_Night_0.png`: all heading and body styles in primary, secondary and disabled text, plus accent, warning, critical and link text.
- `stonechat_ControlsSheet_Night_0.png`: buttons (filled, outlined, text, destructive, disabled), text and search fields, an invalid field, switches, checkboxes and radios on and off, floating buttons, counters, unread dot, snackbar, top app bar.
- `stonechat_ListsSheet_Night_0.png`: section header, list items with icon, supporting text, switch, counter, radio, disabled; initials avatars.
- `stonechat_DialogSample_Night_0.png`: Element's `ConfirmationDialog`.
- `stonechat_ChatSample_Night_0.png`: incoming and outgoing bubble, date chip, composer with the coral send button.
- `stonechat_NetworksListView_Night_0..4.png` replace `img/M04/stonechat_NetworksListView_Night_0..4.png`; `stonechat_NetworkLoginView_Night_0..11.png` replace `img/M04/stonechat_NetworkLoginView_Night_0..11.png`. M4's Day images are not replaced. M5's inbox is not merged, so there are no inbox images yet.

Plain answers to the brief's questions:

- *Does any Element screen in the gallery still show green?* No. Success tokens stay Element's green by decision (the palette sheet shows `textSuccessPrimary` `#129A78`), but no component in the gallery renders it. The stretch (Element's own Settings and chat screens through their own previews) was not done, so those screens are checked only through their tokens and the components in the gallery. Known green left on purpose: the logo and onboarding backgrounds (M9).
- *Are the Night previews of M4 in line with the mockup values?* Yes. Pixel values read from the PNGs: background `#141415` (canvas), avatar fill `#2C2C2F`, coral `#FF8A73` on the floating buttons and switches, incoming bubble `#222224`, outgoing bubble `#482E2A`. These are the mockup values.
- *Did dark-only need more than the edits listed?* Yes, two small ones: `withColoredPeriod` (a hard-coded green) and three lines in `MaterialColorSchemeDark.kt` (snackbar, tint and scrim greys), see Decisions 2 and 2b.

Not verified: anything on a phone, the Day (light) palette, Element's own screens beyond the gallery components.

## Changes

New files:

- `libraries/compound/src/main/kotlin/ca/gureet/stonechat/compound/StonechatColors.kt`: `StonechatGraphite`, `StonechatCoral`, `StonechatAmber`, `StonechatCoralLight`, `StonechatAliases`, `stonechatColorsDark` (a full copy of `compoundColorsDark`), `stonechatColorsLight` (`compoundColorsLight.copy(...)`), and `Flow<Theme>.alwaysDark()`.
- `libraries/compound/src/test/kotlin/ca/gureet/stonechat/compound/StonechatColorsTest.kt`.
- `features/networks/uitests/src/main/kotlin/ca/gureet/stonechat/features/themegallery/`: `PaletteSheet.kt`, `ComponentSheet.kt` (text, controls, lists, dialog), `ChatSample.kt`.
- `features/networks/uitests/src/test/kotlin/.../ThemeGalleryPreviewsTest.kt`: second Paparazzi harness that honours `heightDp`, so tall sheets are not cut off.

Changed in Stonechat's own files: `NetworksPreviewsTest.kt` scans `ca.gureet.stonechat.features` (widened, as the M5 brief asks) and leaves the gallery to its own harness; `.github/workflows/stonechat-build.yml` runs the new unit tests and a splash colour check.

Element files edited: see the ledger in `UPSTREAM.md` (14 rows, all marked `STONECHAT:`).

## Decisions

1. **Dark only is forced in `ElementThemeApp`** with a one-line `Flow<Theme>.alwaysDark()` (new file) and `initial = Theme.Dark`, so the first frame is dark too. `mapToTheme` and `Theme.kt` are untouched.
2. **`withColoredPeriod` (`AnnotatedStrings.kt`) is edited**, one line. It hard-coded Element's green for the full stop after titles on the secure backup, account deactivation and analytics opt-in screens, which stay in the app. The brief did not list it; the rule allows a line or two. It now uses `StonechatCoral.rest`.
2b. **`MaterialColorSchemeDark.kt` is edited**, three lines. The first CI render showed the snackbar light and blue-grey: Compound's Material colour scheme names `DarkColorTokens.colorGray1000` (`surfaceTint`), `colorGray1300` (`inverseSurface`) and `colorGray300` (`scrim`) directly, which the brief's list of hard-coded greys did not include. They now use the same steps of `StonechatGraphite`.
3. **`ElementXApplication` line done.** `AppCompatDelegate.setDefaultNightMode(MODE_NIGHT_YES)` is one line plus an import, so it was not skipped.
4. **Widened the previews scan** to `ca.gureet.stonechat.features` (M5 has not merged), with the gallery package filtered out of the first harness so images are not rendered twice.
5. **Chat sample draws its bubbles and composer** from design-system parts and the `ColorAliases` colours, because `features/messages/impl` is not a dependency of the previews module (the brief allows this).
6. **No extended FAB component exists** in the designsystem, so the "extended" floating button in the gallery is a `FloatingActionButton` with an icon and a label inside.
7. **Textcolour exception recorded:** Element's `textCriticalPrimary` (`#FD3E3C`, not changed) has a contrast of 4.49 to 1 on `#222224` (`bgSubtleSecondary` and `bgCanvasDefaultLevel1`). The test allows 4.4 for that one pair and 4.5 everywhere else, as the brief says to record and leave it.
8. **Light palette** follows the brief: `#C2432B` (5.08 to 1 on white) for rest; hovered, pressed, subtle, badge, border, tertiary and the action gradient are my derived steps, not tuned.
9. **The stretch (Element's own screens through a second harness) was not done**, first in the brief's cut order.
10. **Aliases not named in the brief:** `progressIndicatorTrackColor`, `pinnedMessageBannerIndicator` and `pinnedMessageBannerBorder` use alpha greys from Element's ramp and were left as they are. `floatingDateBadgeBackground` uses `bgSubtlePrimary` (gray400), a token.

## Problems and open questions for the Director

- Hard-coded colours left, found by searching main sources for `Color(0x`, `toColorInt`, hex strings:
  - Stonechat's own code: `NetworkLoginView.kt` `Color.White` behind the QR code. Deliberate: a QR code needs a light background to scan. Not a bug.
  - Element, left on purpose for M9: `ElementLogoAtom` shadows, `OnboardingBackground`, `LightGradientBackground` (green and blue gradients), `SunsetPage` canvas colours.
  - Element, left (not themed screens): `Slider` track colour, `ProtectedView` scrim, `LegacyColors.LinkColor` (blue), the viewfolder's log colours (debug screen).
- M4's "Signed out. Tap to reconnect." line is Element's red (`textCriticalPrimary`) in the Networks previews; the mockup uses amber for that text. Not changed (M4's screen, and amber is available as `textWarningPrimary`).
- Element's accent also colours sender names in group chats, now neutral (decision 3 of the brief): M10 to revisit.

## For the next hand test

- No white flash at start on a phone set to light mode; status bar and navigation bar icons readable (dark parent theme).
- The notification accent colour (coral) and a notification avatar for a chat with no picture.
- The keyboard focus ring is still Element's blue (`borderFocused`).
- Settings, a chat and a dialog in the real colours; Settings has no Appearance row.

## Handoff

1. The dark palette is a full copy of Compound's `compoundColorsDark`. A token added by a later Compound release fails the build in `StonechatColors.kt` (U1): choose its colour there, then add it to the tests if it is an accent or a grey.
2. Ramp rule: a token that pointed at `DarkColorTokens.colorGray<N>` or `colorThemeBg` points at `StonechatGraphite.gray<N>` or `canvas`; the test `tokens outside the override tables follow Compound` enforces it.
3. All Stonechat colour values live in `StonechatColors.kt`. No other Stonechat file may hold a hex value. The splash colours in `colors.xml` must equal `StonechatGraphite.canvas`; a CI step checks it.
4. Dark only is applied in `ElementThemeApp` (`alwaysDark()`). To bring the theme setting back (M13), remove that call and the `initial = Theme.Dark`, and remove `showThemeChoice = false` in `PreferencesRootNode`.
5. The theme gallery previews are in `features/networks/uitests` under `themegallery`; they use `heightDp` for tall images, which only `ThemeGalleryPreviewsTest` honours.

## Palette as built (dark)

Graphite ramp:

| Step | Element value | Stonechat value |
|---|---|---|
| canvas / colorThemeBg | #101317 | #141415 |
| gray100 | #14171B | #18181A |
| gray200 | #181A1F | #1C1C1E |
| gray300 | #1D1F24 | #222224 |
| gray400 | #26282D | #2C2C2F |
| gray500 | #323539 | #38383C |
| gray600 | #3C3F44 | #48484C |
| gray700 | #4A4F55 | #626266 |
| gray800 | #656C76 | #8A8A8F |
| gray900 | #808994 | #A4A4A8 |
| gray1000 | #9199A4 | #B2B2B6 |
| gray1100 | #A3AAB4 | #C0C0C4 |
| gray1200 | #BDC3CC | #D0D0D3 |
| gray1300 | #D9DEE4 | #DEDEE0 |
| gray1400 | #EBEEF2 | #EDEDEE |

Overrides (every other token is a copy of Element's value or a ramp step):

| Token | Element source | Element value | Stonechat value |
|---|---|---|---|
| `bgAccentHovered` | `colorGreen1000` | #17AC84 | #FF9A85 |
| `bgAccentPressed` | `colorGreen1100` | #1FC090 | #FFAA98 |
| `bgAccentRest` | `colorGreen900` | #129A78 | #FF8A73 |
| `bgAccentSelected` | `colorAlphaGreen300` | #002412 | #FF8A73 (alpha 33) |
| `bgAccentSubtle` | `colorGreen200` | #001F0E | #482E2A |
| `bgBadgeAccent` | `colorGreen400` | #002E1B | #482E2A |
| `bgDecorative1` | `colorLime300` | #002600 | #2C2C2F |
| `bgDecorative2` | `colorCyan300` | #001B4E | #2C2C2F |
| `bgDecorative3` | `colorFuchsia300` | #37004E | #2C2C2F |
| `bgDecorative4` | `colorPurple300` | #22006A | #2C2C2F |
| `bgDecorative5` | `colorPink300` | #450018 | #2C2C2F |
| `bgDecorative6` | `colorOrange300` | #470000 | #2C2C2F |
| `borderAccentPrimary` | `colorGreen900` | #129A78 | #FF8A73 |
| `borderAccentSubtle` | `colorGreen700` | #005A43 | #9A4E42 |
| `gradientActionStop1` | `colorGreen1100` | #1FC090 | #FFAA98 |
| `gradientActionStop2` | `colorGreen900` | #129A78 | #FF8A73 |
| `gradientActionStop3` | `colorGreen700` | #005A43 | #9A4E42 |
| `gradientActionStop4` | `colorGreen500` | #003D29 | #6A3A33 |
| `gradientSubtleStop1` | `colorAlphaGreen500` | #003D29 | #FF8A73 (alpha 66) |
| `gradientSubtleStop2` | `colorAlphaGreen400` | #002E1B | #FF8A73 (alpha 4D) |
| `gradientSubtleStop3` | `colorAlphaGreen300` | #002412 | #FF8A73 (alpha 33) |
| `gradientSubtleStop4` | `colorAlphaGreen200` | #001F0E | #FF8A73 (alpha 1A) |
| `gradientSubtleStop5` | `colorAlphaGreen100` | #001F0C | #FF8A73 (alpha 0D) |
| `iconAccentPrimary` | `colorGreen900` | #129A78 | #FF8A73 |
| `iconAccentTertiary` | `colorGreen800` | #007A62 | #E5775F |
| `iconWarningPrimary` | `colorOrange900` | #DA670D | #E5B567 |
| `textActionAccent` | `colorGreen900` | #129A78 | #FF8A73 |
| `textBadgeAccent` | `colorGreen1100` | #1FC090 | #FFAA98 |
| `textDecorative1` | `colorLime1100` | #56C02C | #D4D4D7 |
| `textDecorative2` | `colorCyan1100` | #21BACD | #D4D4D7 |
| `textDecorative3` | `colorFuchsia1100` | #D991DE | #D4D4D7 |
| `textDecorative4` | `colorPurple1100` | #AD9CFE | #D4D4D7 |
| `textDecorative5` | `colorPink1100` | #FE84A2 | #D4D4D7 |
| `textDecorative6` | `colorOrange1100` | #F6913D | #D4D4D7 |
| `textWarningPrimary` | `colorOrange900` | #DA670D | #E5B567 |

Light palette: `compoundColorsLight.copy(...)` with the accent family replaced (rest `#C2432B`, hovered `#A93A24`, pressed `#8F301D`, subtle `#FBE3DD`, badge `#F6CFC6`, border `#E58C7A`, tertiary `#D4513A`, gradient `#F0B3A5`, `#E58C7A`, `#C2432B`, `#8F301D`).
