/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.privacy.impl

import android.app.Activity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ca.gureet.stonechat.features.privacy.api.PrivacyEntryPoint
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import com.bumble.appyx.core.plugin.Plugin
import com.bumble.appyx.core.plugin.plugins
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedInject
import io.element.android.annotations.ContributesNode
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.androidutils.browser.openUrlInChromeCustomTab
import io.element.android.libraries.architecture.callback
import io.element.android.libraries.architecture.inputs
import io.element.android.libraries.di.SessionScope

@ContributesNode(SessionScope::class)
@AssistedInject
class PrivacyNode(
    @Assisted buildContext: BuildContext,
    @Assisted plugins: List<Plugin>,
    presenterFactory: PrivacyPresenter.Factory,
) : Node(buildContext, plugins = plugins) {
    private val params: PrivacyEntryPoint.Params = inputs()
    private val callback: PrivacyEntryPoint.Callback = callback()
    private val presenter = presenterFactory.create(params, plugins<AutoLockPinGate>().first())

    /** As Element's Settings root opens it: a custom tab, themed like the app. */
    private fun openAccountPage(activity: Activity, isDark: Boolean) {
        val url = params.accountManagementUrl ?: return
        activity.openUrlInChromeCustomTab(null, darkTheme = isDark, url = url)
    }

    @Composable
    override fun View(modifier: Modifier) {
        val state = presenter.present()
        val activity = requireNotNull(LocalActivity.current)
        val isDark = !ElementTheme.isLightTheme
        PrivacyView(
            state = state,
            onBackClick = ::navigateUp,
            onVerificationClick = callback::navigateToSecureBackup,
            onAppLockClick = callback::navigateToAppLock,
            onBlockedUsersClick = callback::navigateToBlockedUsers,
            onManageAccountClick = { openAccountPage(activity, isDark) },
            modifier = modifier,
        )
    }
}
