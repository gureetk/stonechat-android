/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.settings

import ca.gureet.stonechat.features.push.api.PushStatus
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.gureet.stonechat.features.networks.api.NetworksCount
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.theme.Theme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.preferences.impl.R
import io.element.android.features.preferences.impl.root.PreferencesRootEvent
import io.element.android.features.preferences.impl.root.PreferencesRootState
import io.element.android.libraries.designsystem.atomic.atoms.RedIndicatorAtom
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.components.preferences.PreferencePage
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.utils.CommonDrawables
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarHost
import io.element.android.libraries.designsystem.utils.snackbar.rememberSnackbarHostState
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.ui.model.getAvatarData
import io.element.android.libraries.testtags.TestTags
import io.element.android.libraries.testtags.testTag

/** Test tags of the Settings root, seen by UI Automator and Maestro as resource IDs. */
object StonechatSettingsTestTag {
    const val NETWORKS = "stonechat-settings-networks"
    const val NOTIFICATIONS = "stonechat-settings-notifications"

    /** M13a's tag, kept so its smoke flows still find the row. */
    const val APPEARANCE = "stonechat-settings-appearance"
    const val MEDIA = "stonechat-settings-media"
    const val PRIVACY = "stonechat-settings-privacy"
    const val ABOUT = "stonechat-settings-about"
    const val DEVELOPER = "stonechat-settings-developer"
    const val SIGN_OUT = "stonechat-settings-sign-out"
    const val VERSION = "stonechat-settings-version"
}

@OptIn(ExperimentalComposeUiApi::class)
private fun Modifier.stonechatTestTag(tag: String): Modifier = semantics {
    testTag = tag
    testTagsAsResourceId = true
}

/**
 * M13b: Stonechat's Settings root (mockups `Settings.dc.html`, `Light-Settings.dc.html`; brief decision 6), drawn by
 * `PreferencesRootNode` in place of Element's `PreferencesRootView`, from the same [PreferencesRootState] and the node's
 * callbacks. Rows: the user card, Networks, Notifications, Appearance, Media upload quality, Privacy and security, About,
 * Sign out. Not drawn: the mockup's Chats row (archive is after version 1), Element's multi-account block, user status,
 * account and device management, link new device, encryption, moderation, report a problem, deactivate, analytics, labs,
 * location sharing (brief Part 8; encryption, moderation and the account page move to Privacy and security). Developer
 * options appear as a row only after eight taps on the version line, as in Element.
 */
@Composable
fun StonechatSettingsRootView(
    state: PreferencesRootState,
    stonechatState: StonechatSettingsState,
    onBackClick: () -> Unit,
    onEditProfileClick: (MatrixUser) -> Unit,
    onOpenNetworks: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenMediaSettings: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenDeveloperSettings: () -> Unit,
    onSignOutClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val snackbarHostState = rememberSnackbarHostState(snackbarMessage = state.snackbarMessage)
    PreferencePage(
        title = stringResource(R.string.stonechat_settings_title),
        onBackClick = onBackClick,
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) {
        UserCard(
            user = state.myUser,
            modifier = Modifier
                .testTag(TestTags.settingsUserProfile)
                .clickable { onEditProfileClick(state.myUser) },
        )
        SettingsRow(
            icon = CompoundIcons.Link(),
            title = R.string.stonechat_settings_networks,
            subtitle = networksSubtitle(stonechatState.networks),
            tag = StonechatSettingsTestTag.NETWORKS,
            onClick = onOpenNetworks,
        )
        // M14: "Delivered by ntfy (UnifiedPush)", "Not set up" or "Problem" (app-screens.md choice 7).
        SettingsRow(
            icon = CompoundIcons.Notifications(),
            title = R.string.stonechat_settings_notifications,
            subtitle = pushSubtitle(stonechatState.pushStatus),
            tag = StonechatSettingsTestTag.NOTIFICATIONS,
            onClick = onOpenNotificationSettings,
        )
        SettingsRow(
            icon = CompoundIcons.DarkMode(),
            title = R.string.stonechat_settings_appearance,
            subtitle = stringResource(appearanceSubtitle(stonechatState.theme, stonechatState.isGraphiteIcon)),
            tag = StonechatSettingsTestTag.APPEARANCE,
            onClick = onOpenAppearance,
        )
        SettingsRow(
            icon = CompoundIcons.Image(),
            title = R.string.stonechat_settings_media,
            subtitle = null,
            tag = StonechatSettingsTestTag.MEDIA,
            onClick = onOpenMediaSettings,
        )
        SettingsRow(
            icon = CompoundIcons.Shield(),
            title = R.string.stonechat_settings_privacy,
            // Element's rule: the secure-backup row shows once the session needs no more verifying.
            subtitle = stringResource(
                if (state.preferencesAccountState.showSecureBackup) R.string.stonechat_settings_privacy_verified else R.string.stonechat_settings_privacy_not_verified
            ),
            tag = StonechatSettingsTestTag.PRIVACY,
            showBadge = state.preferencesAccountState.showSecureBackupBadge,
            onClick = onOpenPrivacy,
        )
        SettingsRow(
            icon = CompoundIcons.Info(),
            title = R.string.stonechat_settings_about,
            subtitle = stringResource(R.string.stonechat_settings_about_subtitle, state.version),
            tag = StonechatSettingsTestTag.ABOUT,
            onClick = onOpenAbout,
        )
        // As Element: at the end, so nothing bad happens if the user taps eight times to show it.
        AnimatedVisibility(visible = state.showDeveloperSettings) {
            SettingsRow(
                icon = CompoundIcons.Code(),
                title = R.string.stonechat_settings_developer,
                subtitle = null,
                tag = StonechatSettingsTestTag.DEVELOPER,
                onClick = onOpenDeveloperSettings,
            )
        }
        SettingsRow(
            icon = CompoundIcons.SignOut(),
            title = R.string.stonechat_settings_sign_out,
            subtitle = null,
            tag = StonechatSettingsTestTag.SIGN_OUT,
            isDestructive = true,
            onClick = onSignOutClick,
        )
        VersionFooter(
            version = state.version,
            onClick = if (!state.showDeveloperSettings) {
                { state.eventSink(PreferencesRootEvent.OnVersionInfoClick) }
            } else {
                null
            },
        )
    }
}

@Composable
private fun networksSubtitle(count: NetworksCount?): String? = when {
    count == null -> null
    count.needsAttention > 0 -> pluralStringResource(
        R.plurals.stonechat_settings_networks_attention,
        count.needsAttention,
        count.connected,
        count.needsAttention,
    )
    count.connected > 0 -> stringResource(R.string.stonechat_settings_networks_connected, count.connected)
    else -> stringResource(R.string.stonechat_settings_networks_none)
}

@StringRes
private fun appearanceSubtitle(theme: Theme, isGraphiteIcon: Boolean): Int = when (theme) {
    Theme.Dark, Theme.Black -> if (isGraphiteIcon) R.string.stonechat_settings_appearance_dark_graphite else R.string.stonechat_settings_appearance_dark_coral
    Theme.Light -> if (isGraphiteIcon) R.string.stonechat_settings_appearance_light_graphite else R.string.stonechat_settings_appearance_light_coral
    Theme.System -> if (isGraphiteIcon) R.string.stonechat_settings_appearance_system_graphite else R.string.stonechat_settings_appearance_system_coral
}

/** The mockup's card: a 60 dp avatar, 16 dp gap, the name (18/24 medium) over the Matrix ID (14/20, secondary). */
@Composable
private fun UserCard(
    user: MatrixUser,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Avatar(
            avatarData = user.getAvatarData(size = AvatarSize.UserPreference),
            avatarType = AvatarType.User,
            forcedAvatarSize = 60.dp,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = user.displayName?.takeIf { it.isNotBlank() } ?: user.userId.value,
                style = ElementTheme.typography.fontBodyLgMedium.copy(fontSize = 18.sp, lineHeight = 24.sp),
                color = ElementTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!user.displayName.isNullOrBlank()) {
                Text(
                    text = user.userId.value,
                    style = ElementTheme.typography.fontBodyMdRegular,
                    color = ElementTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** The mockup's row: 64 dp high, 20 dp side padding, a 24 dp secondary icon, 20 dp gap, title 16/22, second line 14/20. */
@Composable
private fun SettingsRow(
    icon: ImageVector,
    @StringRes title: Int,
    subtitle: String?,
    tag: String,
    onClick: () -> Unit,
    isDestructive: Boolean = false,
    showBadge: Boolean = false,
) {
    val titleColor = if (isDestructive) ElementTheme.colors.textCriticalPrimary else ElementTheme.colors.textPrimary
    val iconColor = if (isDestructive) ElementTheme.colors.iconCriticalPrimary else ElementTheme.colors.iconSecondary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .stonechatTestTag(tag)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(24.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(title),
                style = ElementTheme.typography.fontBodyLgRegular,
                color = titleColor,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = ElementTheme.typography.fontBodyMdRegular,
                    color = ElementTheme.colors.textSecondary,
                )
            }
        }
        if (showBadge) {
            // Element's badge for a recovery that needs the user (its Encryption row's ListItemContent.Badge).
            RedIndicatorAtom()
        }
    }
}

@Composable
private fun ColumnScope.VersionFooter(
    version: String,
    onClick: (() -> Unit)?,
) {
    Text(
        modifier = Modifier
            .align(Alignment.CenterHorizontally)
            .stonechatTestTag(StonechatSettingsTestTag.VERSION)
            .clickable(enabled = onClick != null, onClick = onClick ?: {})
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp),
        textAlign = TextAlign.Center,
        text = version,
        style = ElementTheme.typography.fontBodySmRegular,
        color = ElementTheme.colors.textSecondary,
    )
}

@PreviewsDayNight
@Composable
internal fun StonechatSettingsRootViewPreview(
    @PreviewParameter(StonechatSettingsPreviewProvider::class) preview: StonechatSettingsPreview,
) = ElementPreview(drawableFallbackForImages = CommonDrawables.sample_avatar) {
    StonechatSettingsRootView(
        state = preview.root,
        stonechatState = preview.stonechat,
        onBackClick = {},
        onEditProfileClick = {},
        onOpenNetworks = {},
        onOpenNotificationSettings = {},
        onOpenAppearance = {},
        onOpenMediaSettings = {},
        onOpenPrivacy = {},
        onOpenAbout = {},
        onOpenDeveloperSettings = {},
        onSignOutClick = {},
    )
}

/** M14: the Notifications row's second line, from the push status. */
@Composable
private fun pushSubtitle(status: PushStatus): String? = when (status) {
    is PushStatus.Active -> stringResource(R.string.stonechat_settings_notifications_active, status.distributorName)
    PushStatus.NotSetUp -> stringResource(R.string.stonechat_settings_notifications_not_set_up)
    is PushStatus.Problem -> stringResource(R.string.stonechat_settings_notifications_problem)
    PushStatus.Registering -> null
}
