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
import io.element.android.compound.theme.Theme
import io.element.android.compound.tokens.generated.SemanticColors
import io.element.android.compound.tokens.generated.compoundColorsLight
import io.element.android.compound.tokens.generated.internal.DarkColorTokens
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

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

/** The accent family of the light palette: a deeper coral that keeps 4.5 to 1 against white. Not shown to users in this version. */
object StonechatCoralLight {
    val rest = Color(0xFFC2432B)
    val hovered = Color(0xFFA93A24)
    val pressed = Color(0xFF8F301D)
    val selected = Color(0x33C2432B)
    val subtle = Color(0xFFFBE3DD)
    val badge = Color(0xFFF6CFC6)
    val border = Color(0xFFE58C7A)
    val tertiary = Color(0xFFD4513A)
    val gradient1 = Color(0xFFF0B3A5)
    val alpha40 = Color(0x66C2432B)
    val alpha30 = Color(0x4DC2432B)
    val alpha20 = Color(0x33C2432B)
    val alpha10 = Color(0x1AC2432B)
    val alpha05 = Color(0x0DC2432B)
}

/** The ramp-dependent colours of the chat bubbles and a few aliases (see ColorAliases.kt in designsystem). */
object StonechatAliases {
    val messageFromMeBackground = StonechatCoral.subtle
    val messageFromOtherBackground = StonechatGraphite.gray300
    val pinDigitBg = StonechatGraphite.gray400
    val temporaryColorBgSpecial = StonechatGraphite.gray400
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

/** The light palette: Compound's light with the accent family swapped for a deeper coral. Not shown in this version (dark only). */
@OptIn(CoreColorToken::class)
val stonechatColorsLight: SemanticColors = compoundColorsLight.copy(
    bgAccentRest = StonechatCoralLight.rest,
    bgAccentHovered = StonechatCoralLight.hovered,
    bgAccentPressed = StonechatCoralLight.pressed,
    bgAccentSelected = StonechatCoralLight.selected,
    bgAccentSubtle = StonechatCoralLight.subtle,
    bgBadgeAccent = StonechatCoralLight.badge,
    textBadgeAccent = StonechatCoralLight.pressed,
    borderAccentPrimary = StonechatCoralLight.rest,
    borderAccentSubtle = StonechatCoralLight.border,
    iconAccentPrimary = StonechatCoralLight.rest,
    iconAccentTertiary = StonechatCoralLight.tertiary,
    textActionAccent = StonechatCoralLight.rest,
    gradientActionStop1 = StonechatCoralLight.gradient1,
    gradientActionStop2 = StonechatCoralLight.border,
    gradientActionStop3 = StonechatCoralLight.rest,
    gradientActionStop4 = StonechatCoralLight.pressed,
    gradientSubtleStop1 = StonechatCoralLight.alpha40,
    gradientSubtleStop2 = StonechatCoralLight.alpha30,
    gradientSubtleStop3 = StonechatCoralLight.alpha20,
    gradientSubtleStop4 = StonechatCoralLight.alpha10,
    gradientSubtleStop5 = StonechatCoralLight.alpha05,
)

/** STONECHAT: dark only in this version. Applied where the theme is chosen (ElementThemeApp), whatever the setting says. */
fun Flow<Theme>.alwaysDark(): Flow<Theme> = map { Theme.Dark }
