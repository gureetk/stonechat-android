/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

// M6: Stonechat's palette, graphite with one coral accent. This file holds every Stonechat colour value: no other
// Stonechat file may contain a Color(0x...) or a hex string. It lives in libraries/compound because ElementTheme
// (in that module) takes these as its defaults, and Compound cannot depend on a Stonechat module.
package ca.gureet.stonechat.compound

import androidx.compose.ui.graphics.Color
import io.element.android.compound.annotations.CoreColorToken
import io.element.android.compound.tokens.generated.SemanticColors
import io.element.android.compound.tokens.generated.internal.DarkColorTokens
import io.element.android.compound.tokens.generated.internal.LightColorTokens

/**
 * The graphite ramp. It replaces Compound's dark grey ramp step for step, so every token keeps its role.
 * The values come from the mockups (see stonechat/build-log/M06-theme.md); "derived" steps lie between their neighbours.
 */
object StonechatGraphite {
    /** Replaces Compound's `colorThemeBg`: the screen background. */
    val canvas = Color(0xFF141415)
    val gray100 = Color(0xFF18181A)
    val gray200 = Color(0xFF1C1C1E)

    /** Raised surface: search pill, chips, incoming bubbles, date chip. */
    val gray300 = Color(0xFF222224)

    /** Raised surface 2: avatars. */
    val gray400 = Color(0xFF2C2C2F)
    val gray500 = Color(0xFF38383C)
    val gray600 = Color(0xFF48484C)
    val gray700 = Color(0xFF626266)

    /** Tertiary text: times, chevrons. */
    val gray800 = Color(0xFF8A8A8F)

    /** Secondary text. */
    val gray900 = Color(0xFFA4A4A8)
    val gray1000 = Color(0xFFB2B2B6)
    val gray1100 = Color(0xFFC0C0C4)
    val gray1200 = Color(0xFFD0D0D3)
    val gray1300 = Color(0xFFDEDEE0)

    /** Primary text, and the selected chip. */
    val gray1400 = Color(0xFFEDEDEE)

    /** Neutral avatar pair, used for all six decorative colour pairs. */
    val avatarBackground = Color(0xFF2C2C2F)
    val avatarText = Color(0xFFD4D4D7)
}

/** The coral accent family of the dark palette. */
object StonechatCoral {
    val rest = Color(0xFFFF8A73)
    val hovered = Color(0xFFFF9A85)
    val pressed = Color(0xFFFFAA98)

    /** 20% coral. */
    val selected = Color(0x33FF8A73)

    /** The mockup's 22% coral over the canvas: the outgoing bubble. */
    val subtle = Color(0xFF482E2A)
    val border = Color(0xFF9A4E42)
    val tertiary = Color(0xFFE5775F)
    val gradientDeep = Color(0xFF6A3A33)
    val alpha40 = Color(0x66FF8A73)
    val alpha30 = Color(0x4DFF8A73)
    val alpha20 = Color(0x33FF8A73)
    val alpha10 = Color(0x1AFF8A73)
    val alpha05 = Color(0x0DFF8A73)
}

/** The mockup's amber, for "Signed out. Tap to reconnect." */
object StonechatAmber {
    val warning = Color(0xFFE5B567)
}

/**
 * M13a: the light ramp, warm greys read from the light mockups (`Light-*.dc.html`, 2026-12-09). It replaces Compound's light grey ramp
 * step for step, as [StonechatGraphite] does in dark. Canvas, gray300, gray400, gray900 and gray1400 are mockup values; the other steps
 * are derived between their neighbours.
 */
object StonechatStone {
    /** Replaces Compound's light `colorThemeBg` as the screen background. The light splash colour must equal it (CI checks). */
    val canvas = Color(0xFFFAF8F7)

    /** Inputs, sheets and dialogs: the mockups' white. */
    val white = Color(0xFFFFFFFF)
    val gray100 = Color(0xFFF7F5F4)
    val gray200 = Color(0xFFF4F1F0)

    /** Raised surface: cards, rows, chips, incoming bubbles. */
    val gray300 = Color(0xFFF1EEEC)

    /** Raised surface 2 and borders (the mockups' `#E6E0DD`). */
    val gray400 = Color(0xFFE6E0DD)
    val gray500 = Color(0xFFD8D2CF)
    val gray600 = Color(0xFFC7C1BE)
    val gray700 = Color(0xFFADA7A4)

    /** Tertiary text: disabled text and tertiary icons. */
    val gray800 = Color(0xFF857F7C)

    /** Secondary text. */
    val gray900 = Color(0xFF6B6563)
    val gray1000 = Color(0xFF5D5755)
    val gray1100 = Color(0xFF4F4A48)
    val gray1200 = Color(0xFF3F3B3A)
    val gray1300 = Color(0xFF2D2B2A)

    /** Primary text. */
    val gray1400 = Color(0xFF1C1B1B)

    /** Neutral avatar pair of the light mockups, used for all six decorative colour pairs. */
    val avatarBackground = Color(0xFFF1EEEC)
    val avatarText = Color(0xFF1C1B1B)
}

/** The accent family of the light palette (M13a: the light mockups' `#C2412A`, which keeps 4.5 to 1 against white and the canvas). */
object StonechatCoralLight {
    val rest = Color(0xFFC2412A)
    val hovered = Color(0xFFA93824)
    val pressed = Color(0xFF8F2F1E)
    val selected = Color(0x33C2412A)

    /** The light mockups' outgoing bubble. */
    val subtle = Color(0xFFFFE3DC)
    val badge = Color(0xFFFFD6CC)
    val border = Color(0xFFE58C7A)

    /** The light mockups' line-icon coral (`#D9533B`, empty inbox and New chat). */
    val tertiary = Color(0xFFD9533B)
    val gradient1 = Color(0xFFF0B3A5)
    val alpha40 = Color(0x66C2412A)
    val alpha30 = Color(0x4DC2412A)
    val alpha20 = Color(0x33C2412A)
    val alpha10 = Color(0x1AC2412A)
    val alpha05 = Color(0x0DC2412A)
}

/** The light mockups' amber (`#8A5300`, "Signed out" on the Networks screen). */
object StonechatAmberLight {
    val warning = Color(0xFF8A5300)
}

/** The ramp-dependent colours of the chat bubbles and a few aliases (see ColorAliases.kt in designsystem). */
object StonechatAliases {
    val messageFromMeBackground = StonechatCoral.subtle
    val messageFromOtherBackground = StonechatGraphite.gray300
    val pinDigitBg = StonechatGraphite.gray400
    val temporaryColorBgSpecial = StonechatGraphite.gray400
}

/** M13a: the light values of the same aliases (ColorAliases.kt in designsystem). */
object StonechatAliasesLight {
    val messageFromMeBackground = StonechatCoralLight.subtle
    val messageFromOtherBackground = StonechatStone.gray300
    val pinDigitBg = StonechatStone.gray300
    val temporaryColorBgSpecial = StonechatStone.gray400
}

/**
 * The dark palette, a full copy of Compound's `compoundColorsDark` (not a `.copy(...)`), so that a token added by a
 * later Compound release breaks the build in the upgrade and gets its colour chosen, instead of slipping in unthemed.
 * Only the grey ramp, the accent family, the warning colour and the decorative pairs differ from Compound's values.
 */
@OptIn(CoreColorToken::class)
val stonechatColorsDark = SemanticColors(
    bgAccentHovered = StonechatCoral.hovered,
    bgAccentPressed = StonechatCoral.pressed,
    bgAccentRest = StonechatCoral.rest,
    bgAccentSelected = StonechatCoral.selected,
    bgAccentSubtle = StonechatCoral.subtle,
    bgActionPrimaryDisabled = StonechatGraphite.gray700,
    bgActionPrimaryHovered = StonechatGraphite.gray1200,
    bgActionPrimaryPressed = StonechatGraphite.gray1100,
    bgActionPrimaryRest = StonechatGraphite.gray1400,
    bgActionSecondaryHovered = DarkColorTokens.colorAlphaGray200,
    bgActionSecondaryPressed = DarkColorTokens.colorAlphaGray300,
    bgActionSecondaryRest = StonechatGraphite.canvas,
    bgActionTertiaryHovered = StonechatGraphite.gray300,
    bgActionTertiaryRest = StonechatGraphite.canvas,
    bgActionTertiarySelected = StonechatGraphite.gray400,
    bgBadgeAccent = StonechatCoral.subtle,
    bgBadgeCritical = DarkColorTokens.colorRed300,
    bgBadgeDefault = StonechatGraphite.canvas,
    bgBadgeInfo = DarkColorTokens.colorBlue400,
    bgBadgePrimary = StonechatGraphite.gray1400,
    bgBadgeSecondary = StonechatGraphite.gray400,
    bgCanvasDefault = StonechatGraphite.canvas,
    bgCanvasDefaultLevel1 = StonechatGraphite.gray300,
    bgCanvasDisabled = StonechatGraphite.gray200,
    bgCriticalHovered = DarkColorTokens.colorRed1000,
    bgCriticalPrimary = DarkColorTokens.colorRed900,
    bgCriticalSubtle = DarkColorTokens.colorRed200,
    bgCriticalSubtleHovered = DarkColorTokens.colorRed300,
    bgDecorative1 = StonechatGraphite.avatarBackground,
    bgDecorative2 = StonechatGraphite.avatarBackground,
    bgDecorative3 = StonechatGraphite.avatarBackground,
    bgDecorative4 = StonechatGraphite.avatarBackground,
    bgDecorative5 = StonechatGraphite.avatarBackground,
    bgDecorative6 = StonechatGraphite.avatarBackground,
    bgInfoSubtle = DarkColorTokens.colorBlue200,
    bgSubtlePrimary = StonechatGraphite.gray400,
    bgSubtleSecondary = StonechatGraphite.gray300,
    bgSubtleSecondaryLevel0 = StonechatGraphite.canvas,
    bgSubtleTertiary = StonechatGraphite.gray100,
    bgSuccessHovered = DarkColorTokens.colorGreen1000,
    bgSuccessPressed = DarkColorTokens.colorGreen1100,
    bgSuccessRest = DarkColorTokens.colorGreen900,
    bgSuccessSubtle = DarkColorTokens.colorGreen200,
    borderAccentPrimary = StonechatCoral.rest,
    borderAccentSubtle = StonechatCoral.border,
    borderCriticalHovered = DarkColorTokens.colorRed1000,
    borderCriticalPrimary = DarkColorTokens.colorRed900,
    borderCriticalSubtle = DarkColorTokens.colorRed500,
    borderDisabled = StonechatGraphite.gray500,
    borderFocused = DarkColorTokens.colorBlue900,
    borderInfoSubtle = DarkColorTokens.colorBlue700,
    borderInteractiveHovered = StonechatGraphite.gray1100,
    borderInteractivePrimary = StonechatGraphite.gray800,
    borderInteractiveSecondary = StonechatGraphite.gray600,
    borderSuccessPrimary = DarkColorTokens.colorGreen900,
    borderSuccessSubtle = DarkColorTokens.colorGreen500,
    gradientActionStop1 = StonechatCoral.pressed,
    gradientActionStop2 = StonechatCoral.rest,
    gradientActionStop3 = StonechatCoral.border,
    gradientActionStop4 = StonechatCoral.gradientDeep,
    gradientCriticalStop1 = DarkColorTokens.colorRed200,
    gradientCriticalStop2 = StonechatGraphite.canvas,
    gradientInfoStop1 = DarkColorTokens.colorBlue200,
    gradientInfoStop2 = StonechatGraphite.canvas,
    gradientSubtleStop1 = StonechatCoral.alpha40,
    gradientSubtleStop2 = StonechatCoral.alpha30,
    gradientSubtleStop3 = StonechatCoral.alpha20,
    gradientSubtleStop4 = StonechatCoral.alpha10,
    gradientSubtleStop5 = StonechatCoral.alpha05,
    gradientSubtleStop6 = DarkColorTokens.colorTransparent,
    iconAccentPrimary = StonechatCoral.rest,
    iconAccentTertiary = StonechatCoral.tertiary,
    iconCriticalPrimary = DarkColorTokens.colorRed900,
    iconDisabled = StonechatGraphite.gray700,
    iconInfoPrimary = DarkColorTokens.colorBlue1100,
    iconOnSolidPrimary = StonechatGraphite.canvas,
    iconPrimary = StonechatGraphite.gray1400,
    iconPrimaryAlpha = DarkColorTokens.colorAlphaGray1400,
    iconQuaternary = StonechatGraphite.gray700,
    iconQuaternaryAlpha = DarkColorTokens.colorAlphaGray700,
    iconSecondary = StonechatGraphite.gray900,
    iconSecondaryAlpha = DarkColorTokens.colorAlphaGray900,
    iconSuccessPrimary = DarkColorTokens.colorGreen900,
    iconTertiary = StonechatGraphite.gray800,
    iconTertiaryAlpha = DarkColorTokens.colorAlphaGray800,
    iconWarningPrimary = StonechatAmber.warning,
    separatorPrimary = StonechatGraphite.gray400,
    separatorSecondary = StonechatGraphite.gray300,
    textActionAccent = StonechatCoral.rest,
    textActionPrimary = StonechatGraphite.gray1400,
    textActionSuccess = DarkColorTokens.colorGreen900,
    textBadgeAccent = StonechatCoral.pressed,
    textBadgeInfo = DarkColorTokens.colorBlue1100,
    textCriticalPrimary = DarkColorTokens.colorRed900,
    textDecorative1 = StonechatGraphite.avatarText,
    textDecorative2 = StonechatGraphite.avatarText,
    textDecorative3 = StonechatGraphite.avatarText,
    textDecorative4 = StonechatGraphite.avatarText,
    textDecorative5 = StonechatGraphite.avatarText,
    textDecorative6 = StonechatGraphite.avatarText,
    textDisabled = StonechatGraphite.gray800,
    textInfoPrimary = DarkColorTokens.colorBlue1100,
    textLinkExternal = DarkColorTokens.colorBlue1100,
    textOnSolidPrimary = StonechatGraphite.canvas,
    textPrimary = StonechatGraphite.gray1400,
    textSecondary = StonechatGraphite.gray900,
    textSuccessPrimary = DarkColorTokens.colorGreen900,
    textWarningPrimary = StonechatAmber.warning,
    isLight = false,
)

/**
 * M13a: the light palette, a full copy of Compound's `compoundColorsLight` (not a `.copy(...)`), for the same reason as the dark one.
 * The grey ramp, the canvas, the accent family, the warning colour and the decorative pairs differ from Compound's values; the level-1
 * canvas (sheets, dialogs) and the text and icons on solid colour are the mockups' white. Success, critical and info stay Element's.
 */
@OptIn(CoreColorToken::class)
val stonechatColorsLight = SemanticColors(
    bgAccentHovered = StonechatCoralLight.hovered,
    bgAccentPressed = StonechatCoralLight.pressed,
    bgAccentRest = StonechatCoralLight.rest,
    bgAccentSelected = StonechatCoralLight.selected,
    bgAccentSubtle = StonechatCoralLight.subtle,
    bgActionPrimaryDisabled = StonechatStone.gray700,
    bgActionPrimaryHovered = StonechatStone.gray1200,
    bgActionPrimaryPressed = StonechatStone.gray1100,
    bgActionPrimaryRest = StonechatStone.gray1400,
    bgActionSecondaryHovered = LightColorTokens.colorAlphaGray200,
    bgActionSecondaryPressed = LightColorTokens.colorAlphaGray300,
    bgActionSecondaryRest = StonechatStone.canvas,
    bgActionTertiaryHovered = StonechatStone.gray300,
    bgActionTertiaryRest = StonechatStone.canvas,
    bgActionTertiarySelected = StonechatStone.gray400,
    bgBadgeAccent = StonechatCoralLight.badge,
    bgBadgeCritical = LightColorTokens.colorRed300,
    bgBadgeDefault = StonechatStone.canvas,
    bgBadgeInfo = LightColorTokens.colorBlue400,
    bgBadgePrimary = StonechatStone.gray1400,
    bgBadgeSecondary = StonechatStone.gray400,
    bgCanvasDefault = StonechatStone.canvas,
    bgCanvasDefaultLevel1 = StonechatStone.white,
    bgCanvasDisabled = StonechatStone.gray200,
    bgCriticalHovered = LightColorTokens.colorRed1000,
    bgCriticalPrimary = LightColorTokens.colorRed900,
    bgCriticalSubtle = LightColorTokens.colorRed200,
    bgCriticalSubtleHovered = LightColorTokens.colorRed300,
    bgDecorative1 = StonechatStone.avatarBackground,
    bgDecorative2 = StonechatStone.avatarBackground,
    bgDecorative3 = StonechatStone.avatarBackground,
    bgDecorative4 = StonechatStone.avatarBackground,
    bgDecorative5 = StonechatStone.avatarBackground,
    bgDecorative6 = StonechatStone.avatarBackground,
    bgInfoSubtle = LightColorTokens.colorBlue200,
    bgSubtlePrimary = StonechatStone.gray400,
    bgSubtleSecondary = StonechatStone.gray300,
    bgSubtleSecondaryLevel0 = StonechatStone.gray300,
    bgSubtleTertiary = StonechatStone.gray100,
    bgSuccessHovered = LightColorTokens.colorGreen1000,
    bgSuccessPressed = LightColorTokens.colorGreen1100,
    bgSuccessRest = LightColorTokens.colorGreen900,
    bgSuccessSubtle = LightColorTokens.colorGreen200,
    borderAccentPrimary = StonechatCoralLight.rest,
    borderAccentSubtle = StonechatCoralLight.border,
    borderCriticalHovered = LightColorTokens.colorRed1000,
    borderCriticalPrimary = LightColorTokens.colorRed900,
    borderCriticalSubtle = LightColorTokens.colorRed500,
    borderDisabled = StonechatStone.gray500,
    borderFocused = LightColorTokens.colorBlue900,
    borderInfoSubtle = LightColorTokens.colorBlue700,
    borderInteractiveHovered = StonechatStone.gray1100,
    borderInteractivePrimary = StonechatStone.gray800,
    borderInteractiveSecondary = StonechatStone.gray600,
    borderSuccessPrimary = LightColorTokens.colorGreen900,
    borderSuccessSubtle = LightColorTokens.colorGreen500,
    gradientActionStop1 = StonechatCoralLight.gradient1,
    gradientActionStop2 = StonechatCoralLight.border,
    gradientActionStop3 = StonechatCoralLight.rest,
    gradientActionStop4 = StonechatCoralLight.pressed,
    gradientCriticalStop1 = LightColorTokens.colorRed200,
    gradientCriticalStop2 = StonechatStone.canvas,
    gradientInfoStop1 = LightColorTokens.colorBlue200,
    gradientInfoStop2 = StonechatStone.canvas,
    gradientSubtleStop1 = StonechatCoralLight.alpha40,
    gradientSubtleStop2 = StonechatCoralLight.alpha30,
    gradientSubtleStop3 = StonechatCoralLight.alpha20,
    gradientSubtleStop4 = StonechatCoralLight.alpha10,
    gradientSubtleStop5 = StonechatCoralLight.alpha05,
    gradientSubtleStop6 = LightColorTokens.colorTransparent,
    iconAccentPrimary = StonechatCoralLight.rest,
    iconAccentTertiary = StonechatCoralLight.tertiary,
    iconCriticalPrimary = LightColorTokens.colorRed900,
    iconDisabled = StonechatStone.gray700,
    iconInfoPrimary = LightColorTokens.colorBlue1100,
    iconOnSolidPrimary = StonechatStone.white,
    iconPrimary = StonechatStone.gray1400,
    iconPrimaryAlpha = LightColorTokens.colorAlphaGray1400,
    iconQuaternary = StonechatStone.gray700,
    iconQuaternaryAlpha = LightColorTokens.colorAlphaGray700,
    iconSecondary = StonechatStone.gray900,
    iconSecondaryAlpha = LightColorTokens.colorAlphaGray900,
    iconSuccessPrimary = LightColorTokens.colorGreen900,
    iconTertiary = StonechatStone.gray800,
    iconTertiaryAlpha = LightColorTokens.colorAlphaGray800,
    iconWarningPrimary = StonechatAmberLight.warning,
    separatorPrimary = StonechatStone.gray400,
    separatorSecondary = StonechatStone.gray300,
    textActionAccent = StonechatCoralLight.rest,
    textActionPrimary = StonechatStone.gray1400,
    textActionSuccess = LightColorTokens.colorGreen900,
    textBadgeAccent = StonechatCoralLight.pressed,
    textBadgeInfo = LightColorTokens.colorBlue1100,
    textCriticalPrimary = LightColorTokens.colorRed900,
    textDecorative1 = StonechatStone.avatarText,
    textDecorative2 = StonechatStone.avatarText,
    textDecorative3 = StonechatStone.avatarText,
    textDecorative4 = StonechatStone.avatarText,
    textDecorative5 = StonechatStone.avatarText,
    textDecorative6 = StonechatStone.avatarText,
    textDisabled = StonechatStone.gray800,
    textInfoPrimary = LightColorTokens.colorBlue1100,
    textLinkExternal = LightColorTokens.colorBlue1100,
    textOnSolidPrimary = StonechatStone.white,
    textPrimary = StonechatStone.gray1400,
    textSecondary = StonechatStone.gray900,
    textSuccessPrimary = LightColorTokens.colorGreen900,
    textWarningPrimary = StonechatAmberLight.warning,
    isLight = true,
)
