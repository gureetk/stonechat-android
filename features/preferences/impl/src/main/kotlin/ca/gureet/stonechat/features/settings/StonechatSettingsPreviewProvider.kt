/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.settings

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import ca.gureet.stonechat.features.networks.api.NetworksCount
import ca.gureet.stonechat.features.push.api.GatewayKind
import ca.gureet.stonechat.features.push.api.PushStatus
import io.element.android.compound.theme.Theme
import io.element.android.features.preferences.impl.account.aPreferencesAccountState
import io.element.android.features.preferences.impl.root.PreferencesRootState
import io.element.android.features.preferences.impl.root.aPreferencesRootState
import io.element.android.libraries.matrix.ui.components.aMatrixUser

/** Both states the Settings root draws from. */
data class StonechatSettingsPreview(
    val root: PreferencesRootState,
    val stonechat: StonechatSettingsState,
)

class StonechatSettingsPreviewProvider : PreviewParameterProvider<StonechatSettingsPreview> {
    override val values: Sequence<StonechatSettingsPreview>
        get() = sequenceOf(
            // 0: the mockup: 3 connected, 1 needs attention; dark, coral; verified.
            aStonechatSettingsPreview(),
            // 1: a new account: nothing connected, not verified, no display name.
            aStonechatSettingsPreview(
                user = aMatrixUser(id = "@alex:example.org", displayName = null),
                isVerified = false,
                networks = NetworksCount(connected = 0, needsAttention = 0),
            ),
            // 2: two connected; light theme and the graphite icon; developer options shown; recovery badge.
            aStonechatSettingsPreview(
                networks = NetworksCount(connected = 2, needsAttention = 0),
                theme = Theme.Light,
                isGraphiteIcon = true,
                showDeveloperSettings = true,
                showSecureBackupBadge = true,
            ),
            // 3: the registry has not answered yet; System theme.
            aStonechatSettingsPreview(networks = null, theme = Theme.System),
            // 4 (M14): notifications not set up.
            aStonechatSettingsPreview(pushStatus = PushStatus.NotSetUp),
        )
}

fun aStonechatSettingsPreview(
    user: io.element.android.libraries.matrix.api.user.MatrixUser = aMatrixUser(id = "@alex:example.org", displayName = "Alex Kim"),
    isVerified: Boolean = true,
    showSecureBackupBadge: Boolean = false,
    showDeveloperSettings: Boolean = false,
    networks: NetworksCount? = NetworksCount(connected = 3, needsAttention = 1),
    theme: Theme = Theme.Dark,
    isGraphiteIcon: Boolean = false,
    pushStatus: PushStatus = PushStatus.Active("ntfy", GatewayKind.Own("ntfy.example.org")),
) = StonechatSettingsPreview(
    root = aPreferencesRootState(
        myUser = user,
        preferencesAccountState = aPreferencesAccountState(
            myUser = user,
            showSecureBackup = isVerified,
            showSecureBackupBadge = showSecureBackupBadge,
        ),
        version = "Version: 26.11.1 (1)",
        showDeveloperSettings = showDeveloperSettings,
        userStatusState = null,
    ),
    stonechat = StonechatSettingsState(
        networks = networks,
        theme = theme,
        isGraphiteIcon = isGraphiteIcon,
        pushStatus = pushStatus,
    ),
)
