/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.preferences.impl.root

import android.app.Activity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ca.gureet.stonechat.features.privacy.api.PrivacyEntryPoint
import ca.gureet.stonechat.features.settings.StonechatSettingsPresenter
import ca.gureet.stonechat.features.settings.StonechatSettingsRootView
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import com.bumble.appyx.core.plugin.Plugin
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedInject
import io.element.android.annotations.ContributesNode
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.preferences.impl.account.PreferencesAccountCallback
import io.element.android.libraries.androidutils.browser.openUrlInChromeCustomTab
import io.element.android.libraries.architecture.callback
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.emoji.api.picker.EmojiPickerRenderer
import io.element.android.libraries.matrix.api.core.SessionId

@ContributesNode(SessionScope::class)
@AssistedInject
class PreferencesRootNode(
    @Assisted buildContext: BuildContext,
    @Assisted plugins: List<Plugin>,
    private val presenter: PreferencesRootPresenter,
    private val emojiPickerRenderer: EmojiPickerRenderer,
    // STONECHAT (M13b): the second lines of Stonechat's Settings rows.
    private val stonechatSettingsPresenter: StonechatSettingsPresenter,
) : Node(buildContext, plugins = plugins) {
    interface Callback : PreferencesAccountCallback, Plugin {
        fun navigateToAddAccount()
        fun navigateToSession(sessionId: SessionId)
        fun navigateToAnalyticsSettings()
        fun navigateToAbout()
        fun navigateToDeveloperSettings()
        fun navigateToLockScreenSettings()
        fun navigateToMediaSettings()
        fun navigateToLocationSettings()
        fun navigateToLabs()

        // STONECHAT: opens the Networks screen. Has a body so Element's other Callback implementations compile unchanged.
        fun navigateToNetworks() {}

        // STONECHAT (M13a): opens the Appearance screen. Has a body for the same reason.
        fun navigateToAppearance() {}

        // STONECHAT (M13b): opens the Privacy and security screen. Has a body for the same reason.
        fun navigateToPrivacy(params: PrivacyEntryPoint.Params) {}
    }

    private val callback: Callback = callback()

    private fun onManageAccountClick(
        activity: Activity,
        url: String?,
        isDark: Boolean,
    ) {
        url?.let {
            activity.openUrlInChromeCustomTab(
                null,
                darkTheme = isDark,
                url = it
            )
        }
    }

    @Composable
    override fun View(modifier: Modifier) {
        val state = presenter.present()
        val activity = requireNotNull(LocalActivity.current)
        val isDark = ElementTheme.isLightTheme.not()

        // STONECHAT (M13b): Stonechat's Settings root replaces Element's PreferencesRootView (kept, unused here), from the same state and
        // callbacks. The rows it does not draw are listed in stonechat/build-log/M13-settings.md (Part 8 inventory).
        StonechatSettingsRootView(
            state = state,
            stonechatState = stonechatSettingsPresenter.present(),
            modifier = modifier,
            onBackClick = this::navigateUp,
            onEditProfileClick = callback::navigateToUserProfile,
            onOpenNetworks = callback::navigateToNetworks,
            onOpenNotificationSettings = callback::navigateToNotificationSettings,
            onOpenAppearance = callback::navigateToAppearance,
            onOpenMediaSettings = callback::navigateToMediaSettings,
            onOpenPrivacy = {
                callback.navigateToPrivacy(
                    PrivacyEntryPoint.Params(
                        showSecureBackup = state.preferencesAccountState.showSecureBackup,
                        showSecureBackupBadge = state.preferencesAccountState.showSecureBackupBadge,
                        accountManagementUrl = state.preferencesAccountState.accountManagementUrl,
                    )
                )
            },
            onOpenAbout = callback::navigateToAbout,
            onOpenDeveloperSettings = callback::navigateToDeveloperSettings,
            onSignOutClick = callback::startSignOutFlow,
        )
    }
}
