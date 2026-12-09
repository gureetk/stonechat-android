/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.settings

import ca.gureet.stonechat.features.networks.api.NetworksCount
import ca.gureet.stonechat.features.push.api.PushStatus
import io.element.android.compound.theme.Theme

/** M13b: what Stonechat's Settings root shows beyond Element's [io.element.android.features.preferences.impl.root.PreferencesRootState]. */
data class StonechatSettingsState(
    /** Null until the registry has answered. */
    val networks: NetworksCount?,
    val theme: Theme,
    val isGraphiteIcon: Boolean,
    /** M14: the Notifications row's second line. */
    val pushStatus: PushStatus = PushStatus.Registering,
)
