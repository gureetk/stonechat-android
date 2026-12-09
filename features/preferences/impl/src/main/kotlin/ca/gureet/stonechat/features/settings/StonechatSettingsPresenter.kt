/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import ca.gureet.stonechat.designsystem.StonechatThemeMirror
import ca.gureet.stonechat.designsystem.withStonechatDefaultTheme
import ca.gureet.stonechat.features.appearance.api.LauncherIconSummary
import ca.gureet.stonechat.features.networks.api.NetworksCount
import ca.gureet.stonechat.features.networks.api.NetworksSummary
import ca.gureet.stonechat.features.push.api.PushStatusService
import dev.zacsweers.metro.Inject
import io.element.android.compound.theme.mapToTheme
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.preferences.api.store.AppPreferencesStore

/** M13b: the second lines of Stonechat's Settings rows (Networks, Appearance). Element's presenter gives the rest. */
@Inject
class StonechatSettingsPresenter(
    private val networksSummary: NetworksSummary,
    private val appPreferencesStore: AppPreferencesStore,
    private val launcherIconSummary: LauncherIconSummary,
    // M14: the Notifications row's second line.
    private val pushStatusService: PushStatusService,
) : Presenter<StonechatSettingsState> {
    @Composable
    override fun present(): StonechatSettingsState {
        val networks by remember { networksSummary.counts() }.collectAsState(initial = null as NetworksCount?)
        val theme by remember {
            appPreferencesStore.getThemeFlow().withStonechatDefaultTheme().mapToTheme(allowBlackTheme = false)
        }.collectAsState(initial = StonechatThemeMirror.DEFAULT_THEME)
        // Read each time Settings is shown again (coming back from Appearance composes this screen anew).
        val isGraphiteIcon = remember { launcherIconSummary.isGraphite() }
        val pushStatus by pushStatusService.status.collectAsState()
        return StonechatSettingsState(
            networks = networks,
            theme = theme,
            isGraphiteIcon = isGraphiteIcon,
            pushStatus = pushStatus,
        )
    }
}
