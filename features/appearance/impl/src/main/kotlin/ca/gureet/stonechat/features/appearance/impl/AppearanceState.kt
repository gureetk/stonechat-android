/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.appearance.impl

import ca.gureet.stonechat.features.appearance.impl.icon.LauncherIcon
import io.element.android.compound.theme.Theme
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

data class AppearanceState(
    /** The current choice: System, Dark or Light. */
    val theme: Theme,
    /** The stored launcher icon (ticked on the screen). */
    val launcherIcon: LauncherIcon,
    val showThemeDialog: Boolean,
    /** True after a switch failed; the next start tries again. */
    val iconSwitchFailed: Boolean,
    val eventSink: (AppearanceEvent) -> Unit,
) {
    val themeOptions: ImmutableList<Theme> get() = THEME_OPTIONS
}

/** The order of the Theme dialog (brief M13, decision 4). Black is not offered (Element's feature flag stays off). */
val THEME_OPTIONS: ImmutableList<Theme> = persistentListOf(Theme.System, Theme.Dark, Theme.Light)

sealed interface AppearanceEvent {
    data object OpenThemeDialog : AppearanceEvent

    data object DismissThemeDialog : AppearanceEvent

    data class SetTheme(val theme: Theme) : AppearanceEvent

    data class SetLauncherIcon(val icon: LauncherIcon) : AppearanceEvent
}
