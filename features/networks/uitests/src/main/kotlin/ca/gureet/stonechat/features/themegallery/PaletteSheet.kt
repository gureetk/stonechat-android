/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.themegallery

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ca.gureet.stonechat.compound.StonechatGraphite
import ca.gureet.stonechat.compound.StonechatStone
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.messageFromMeBackground
import io.element.android.libraries.designsystem.theme.messageFromOtherBackground
import io.element.android.libraries.designsystem.theme.pinDigitBg

/**
 * M6: every Stonechat colour of the milestone's tables as a labelled swatch, on the canvas.
 * M13a: also in Day, where the ramp rows show the light ramp (StonechatStone) and every token row shows the light palette.
 */
@Preview(name = "Night", uiMode = Configuration.UI_MODE_NIGHT_YES, fontScale = 1f, heightDp = 1170)
@Preview(name = "Day", uiMode = Configuration.UI_MODE_NIGHT_NO, fontScale = 1f, heightDp = 1170)
@Composable
internal fun PaletteSheetPreview() = ElementPreview {
    val colors = ElementTheme.colors
    val isLight = ElementTheme.isLightTheme
    Column(
        modifier = Modifier
            .background(colors.bgCanvasDefault)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(if (isLight) "Stonechat palette (Day)" else "Stonechat palette (Night)", style = ElementTheme.typography.fontHeadingSmMedium, color = colors.textPrimary)
        Section(if (isLight) "Stone ramp (light)" else "Graphite ramp")
        Swatch("canvas / bgCanvasDefault", colors.bgCanvasDefault)
        if (isLight) {
            Swatch("white / bgCanvasDefaultLevel1", StonechatStone.white)
            Swatch("gray100", StonechatStone.gray100)
            Swatch("gray200 / bgCanvasDisabled", StonechatStone.gray200)
            Swatch("gray300 / bgSubtleSecondary", StonechatStone.gray300)
            Swatch("gray400 / bgSubtlePrimary", StonechatStone.gray400)
            Swatch("gray500 / borderDisabled", StonechatStone.gray500)
            Swatch("gray600", StonechatStone.gray600)
            Swatch("gray700", StonechatStone.gray700)
            Swatch("gray800 / textDisabled", StonechatStone.gray800)
            Swatch("gray900 / textSecondary", StonechatStone.gray900)
            Swatch("gray1000", StonechatStone.gray1000)
            Swatch("gray1100", StonechatStone.gray1100)
            Swatch("gray1200", StonechatStone.gray1200)
            Swatch("gray1300", StonechatStone.gray1300)
            Swatch("gray1400 / textPrimary", StonechatStone.gray1400)
        } else {
            Swatch("gray100", StonechatGraphite.gray100)
            Swatch("gray200 / bgCanvasDisabled", StonechatGraphite.gray200)
            Swatch("gray300 / bgSubtleSecondary", StonechatGraphite.gray300)
            Swatch("gray400 / bgSubtlePrimary", StonechatGraphite.gray400)
            Swatch("gray500 / borderDisabled", StonechatGraphite.gray500)
            Swatch("gray600", StonechatGraphite.gray600)
            Swatch("gray700", StonechatGraphite.gray700)
            Swatch("gray800 / textDisabled", StonechatGraphite.gray800)
            Swatch("gray900 / textSecondary", StonechatGraphite.gray900)
            Swatch("gray1000", StonechatGraphite.gray1000)
            Swatch("gray1100", StonechatGraphite.gray1100)
            Swatch("gray1200", StonechatGraphite.gray1200)
            Swatch("gray1300", StonechatGraphite.gray1300)
            Swatch("gray1400 / textPrimary", StonechatGraphite.gray1400)
        }
        Section("Coral accent")
        Swatch("bgAccentRest", colors.bgAccentRest)
        Swatch("bgAccentHovered", colors.bgAccentHovered)
        Swatch("bgAccentPressed / textBadgeAccent", colors.bgAccentPressed)
        Swatch("bgAccentSelected (20%)", colors.bgAccentSelected)
        Swatch("bgAccentSubtle / bgBadgeAccent", colors.bgAccentSubtle)
        Swatch("borderAccentSubtle", colors.borderAccentSubtle)
        Swatch("iconAccentTertiary", colors.iconAccentTertiary)
        Swatch("gradientActionStop1", colors.gradientActionStop1)
        Swatch("gradientActionStop2", colors.gradientActionStop2)
        Swatch("gradientActionStop3", colors.gradientActionStop3)
        Swatch("gradientActionStop4", colors.gradientActionStop4)
        Swatch("gradientSubtleStop1 (40%)", colors.gradientSubtleStop1)
        Swatch("gradientSubtleStop3 (20%)", colors.gradientSubtleStop3)
        Swatch("gradientSubtleStop5 (5%)", colors.gradientSubtleStop5)
        Section("Other overrides and aliases")
        Swatch("textWarningPrimary / iconWarningPrimary", colors.textWarningPrimary)
        Swatch("bgDecorative1..6 (avatar)", colors.bgDecorative1)
        Swatch("textDecorative1..6 (avatar text)", colors.textDecorative1)
        Swatch("messageFromMeBackground", colors.messageFromMeBackground)
        Swatch("messageFromOtherBackground", colors.messageFromOtherBackground)
        Swatch("pinDigitBg", colors.pinDigitBg)
        Section("Element's, not changed")
        Swatch("textCriticalPrimary", colors.textCriticalPrimary)
        Swatch("textInfoPrimary / link", colors.textInfoPrimary)
        Swatch("textSuccessPrimary", colors.textSuccessPrimary)
        Swatch("borderFocused", colors.borderFocused)
    }
}

@Composable
private fun Section(title: String) {
    Text(
        text = title,
        style = ElementTheme.typography.fontBodyMdMedium,
        color = ElementTheme.colors.textSecondary,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun Swatch(label: String, color: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .border(1.dp, ElementTheme.colors.borderDisabled, RoundedCornerShape(4.dp))
                .background(color, RoundedCornerShape(4.dp)),
        )
        Text(
            text = label,
            style = ElementTheme.typography.fontBodySmRegular,
            color = ElementTheme.colors.textPrimary,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "#%08X".format(color.toArgb()),
            style = ElementTheme.typography.fontBodySmRegular,
            color = ElementTheme.colors.textSecondary,
        )
    }
}
