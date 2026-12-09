/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.appearance.impl

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import ca.gureet.stonechat.features.appearance.impl.icon.LauncherIcon
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.theme.Theme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.components.dialogs.ListOption
import io.element.android.libraries.designsystem.components.dialogs.SingleSelectionDialog
import io.element.android.libraries.designsystem.components.preferences.PreferencePage
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import kotlinx.collections.immutable.toImmutableList
import ca.gureet.stonechat.appicon.R as AppIconR

/** Test tags of the Appearance screen, seen by UI Automator and Maestro as resource IDs. */
object StonechatAppearanceTestTag {
    const val THEME = "stonechat-appearance-theme"
    const val ICON_CORAL = "stonechat-appearance-icon-coral"
    const val ICON_GRAPHITE = "stonechat-appearance-icon-graphite"
}

@OptIn(ExperimentalComposeUiApi::class)
private fun Modifier.stonechatTestTag(tag: String): Modifier = semantics {
    testTag = tag
    testTagsAsResourceId = true
}

/**
 * M13a: the Appearance screen (mockups `Appearance.dc.html`, `Light-Appearance.dc.html`): the Theme row with the current choice, and
 * the App icon tiles (Coral, the default, and Graphite) with a tick on the current one and the switching warning under them.
 */
@Composable
fun AppearanceView(
    state: AppearanceState,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PreferencePage(
        title = stringResource(R.string.stonechat_appearance_title),
        onBackClick = onBackClick,
        modifier = modifier,
    ) {
        SectionTitle(R.string.stonechat_appearance_theme_section)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .stonechatTestTag(StonechatAppearanceTestTag.THEME)
                .clickable { state.eventSink(AppearanceEvent.OpenThemeDialog) }
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = stringResource(R.string.stonechat_appearance_theme_row),
                style = ElementTheme.typography.fontBodyLgRegular,
                color = ElementTheme.colors.textPrimary,
            )
            Text(
                text = stringResource(state.theme.labelRes()),
                style = ElementTheme.typography.fontBodyMdRegular,
                color = ElementTheme.colors.textSecondary,
            )
        }
        SectionTitle(R.string.stonechat_appearance_icon_section)
        Row(
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            IconTile(
                icon = LauncherIcon.Coral,
                isSelected = state.launcherIcon == LauncherIcon.Coral,
                isDefault = true,
                onClick = { state.eventSink(AppearanceEvent.SetLauncherIcon(LauncherIcon.Coral)) },
            )
            IconTile(
                icon = LauncherIcon.Graphite,
                isSelected = state.launcherIcon == LauncherIcon.Graphite,
                isDefault = false,
                onClick = { state.eventSink(AppearanceEvent.SetLauncherIcon(LauncherIcon.Graphite)) },
            )
        }
        Text(
            text = stringResource(R.string.stonechat_appearance_icon_warning),
            style = ElementTheme.typography.fontBodySmRegular,
            color = ElementTheme.colors.textSecondary,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp),
        )
        if (state.iconSwitchFailed) {
            Text(
                text = stringResource(R.string.stonechat_appearance_icon_failed),
                style = ElementTheme.typography.fontBodySmRegular,
                color = ElementTheme.colors.textCriticalPrimary,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp),
            )
        }
    }
    if (state.showThemeDialog) {
        val options = state.themeOptions
        SingleSelectionDialog(
            title = stringResource(R.string.stonechat_appearance_theme_row),
            options = options.map { ListOption(title = stringResource(it.labelRes())) }.toImmutableList(),
            initialSelection = options.indexOf(state.theme).takeIf { it >= 0 },
            onSelectOption = { index -> state.eventSink(AppearanceEvent.SetTheme(options[index])) },
            onDismissRequest = { state.eventSink(AppearanceEvent.DismissThemeDialog) },
        )
    }
}

@StringRes
private fun Theme.labelRes(): Int = when (this) {
    Theme.System -> R.string.stonechat_appearance_theme_system
    Theme.Light -> R.string.stonechat_appearance_theme_light
    Theme.Dark, Theme.Black -> R.string.stonechat_appearance_theme_dark
}

@Composable
private fun SectionTitle(@StringRes title: Int) {
    Text(
        text = stringResource(title),
        style = ElementTheme.typography.fontBodySmMedium,
        color = ElementTheme.colors.textSecondary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp),
    )
}

@Composable
private fun IconTile(
    icon: LauncherIcon,
    isSelected: Boolean,
    isDefault: Boolean,
    onClick: () -> Unit,
) {
    val tag = when (icon) {
        LauncherIcon.Coral -> StonechatAppearanceTestTag.ICON_CORAL
        LauncherIcon.Graphite -> StonechatAppearanceTestTag.ICON_GRAPHITE
    }
    Column(
        modifier = Modifier
            .width(104.dp)
            .stonechatTestTag(tag)
            .semantics { selected = isSelected }
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // The mockup's ring: 3 dp of canvas, then 2 dp of the accent, around the 72 dp tile.
        Box(
            modifier = Modifier
                .size(82.dp)
                .then(if (isSelected) Modifier.border(2.dp, ElementTheme.colors.bgAccentRest, CircleShape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            LauncherIconImage(icon = icon)
            if (isSelected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(24.dp)
                        .background(ElementTheme.colors.bgCanvasDefault, CircleShape)
                        .padding(2.dp)
                        .background(ElementTheme.colors.bgAccentRest, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = CompoundIcons.Check(),
                        contentDescription = null,
                        tint = ElementTheme.colors.iconOnSolidPrimary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
        Text(
            text = stringResource(
                when (icon) {
                    LauncherIcon.Coral -> R.string.stonechat_appearance_icon_coral
                    LauncherIcon.Graphite -> R.string.stonechat_appearance_icon_graphite
                }
            ),
            style = ElementTheme.typography.fontBodyMdMedium,
            color = ElementTheme.colors.textPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 7.dp),
        )
        if (isDefault) {
            Text(
                text = stringResource(R.string.stonechat_appearance_icon_default),
                style = ElementTheme.typography.fontBodyXsRegular,
                color = ElementTheme.colors.textSecondary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** The launcher icon's own layers (appicon/stonechat), seen through a circle: the visible 72 of the 108-unit adaptive canvas. */
@Composable
private fun LauncherIconImage(icon: LauncherIcon) {
    @DrawableRes val background: Int
    @DrawableRes val foreground: Int
    when (icon) {
        LauncherIcon.Coral -> {
            background = AppIconR.drawable.ic_launcher_background
            foreground = AppIconR.drawable.ic_launcher_foreground
        }
        LauncherIcon.Graphite -> {
            background = AppIconR.drawable.ic_launcher_graphite_background
            foreground = AppIconR.drawable.ic_launcher_graphite_foreground
        }
    }
    Box(
        modifier = Modifier
            .size(72.dp)
            .clip(CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Image(painter = painterResource(background), contentDescription = null, modifier = Modifier.requiredSize(108.dp))
        Image(painter = painterResource(foreground), contentDescription = null, modifier = Modifier.requiredSize(108.dp))
    }
}

@PreviewsDayNight
@Composable
internal fun AppearanceViewPreview(@PreviewParameter(AppearanceStateProvider::class) state: AppearanceState) = ElementPreview {
    AppearanceView(
        state = state,
        onBackClick = {},
    )
}
