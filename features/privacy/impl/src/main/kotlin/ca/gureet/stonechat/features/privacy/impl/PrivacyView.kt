/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.privacy.impl

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import ca.gureet.stonechat.features.privacy.api.AutoLock
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.components.dialogs.ListOption
import io.element.android.libraries.designsystem.components.dialogs.SingleSelectionDialog
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.components.preferences.PreferencePage
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.HorizontalDivider
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.Text
import kotlinx.collections.immutable.toImmutableList

/** Test tags of the Privacy and security screen, seen by UI Automator and Maestro as resource IDs. */
object StonechatPrivacyTestTag {
    const val VERIFICATION = "stonechat-privacy-verification"
    const val APP_LOCK = "stonechat-privacy-app-lock"
    const val AUTO_LOCK = "stonechat-privacy-auto-lock"
    const val HIDE_IN_RECENTS = "stonechat-privacy-hide-in-recents"
    const val BLOCKED_USERS = "stonechat-privacy-blocked-users"
    const val MANAGE_ACCOUNT = "stonechat-privacy-manage-account"
}

@OptIn(ExperimentalComposeUiApi::class)
private fun Modifier.stonechatTestTag(tag: String): Modifier = semantics {
    testTag = tag
    testTagsAsResourceId = true
}

/**
 * M13b: Privacy and security (brief Part 6). No mockup draws it: Element's list rows and tokens, as the Settings screens
 * beside it. Verification and recovery, App lock and Blocked users open Element's own screens.
 */
@Composable
fun PrivacyView(
    state: PrivacyState,
    onBackClick: () -> Unit,
    onVerificationClick: () -> Unit,
    onAppLockClick: () -> Unit,
    onBlockedUsersClick: () -> Unit,
    onManageAccountClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PreferencePage(
        title = stringResource(R.string.stonechat_privacy_title),
        onBackClick = onBackClick,
        modifier = modifier,
    ) {
        if (state.showSecureBackup) {
            ListItem(
                modifier = Modifier.stonechatTestTag(StonechatPrivacyTestTag.VERIFICATION),
                content = { Text(stringResource(R.string.stonechat_privacy_verification)) },
                supportingContent = { Text(stringResource(R.string.stonechat_privacy_verification_subtitle)) },
                leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Key())),
                trailingContent = ListItemContent.Badge.takeIf { state.showSecureBackupBadge },
                onClick = onVerificationClick,
            )
        }
        ListItem(
            modifier = Modifier.stonechatTestTag(StonechatPrivacyTestTag.APP_LOCK),
            content = { Text(stringResource(R.string.stonechat_privacy_app_lock)) },
            supportingContent = { Text(stringResource(R.string.stonechat_privacy_app_lock_subtitle)) },
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Lock())),
            trailingContent = ListItemContent.Text(
                stringResource(if (state.isPinSet) R.string.stonechat_privacy_app_lock_on else R.string.stonechat_privacy_app_lock_off)
            ),
            onClick = onAppLockClick,
        )
        if (state.showAutoLock) {
            ListItem(
                modifier = Modifier.stonechatTestTag(StonechatPrivacyTestTag.AUTO_LOCK),
                content = { Text(stringResource(R.string.stonechat_privacy_auto_lock)) },
                supportingContent = { Text(stringResource(R.string.stonechat_privacy_auto_lock_subtitle)) },
                leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Time())),
                trailingContent = ListItemContent.Text(stringResource(state.autoLock.labelRes())),
                onClick = { state.eventSink(PrivacyEvent.OpenAutoLockDialog) },
            )
        }
        // Brief decision 9: Element's rule, said in a line under the lock rows.
        Text(
            text = stringResource(R.string.stonechat_privacy_app_lock_attempts),
            style = ElementTheme.typography.fontBodySmRegular,
            color = ElementTheme.colors.textSecondary,
            modifier = Modifier.padding(start = 56.dp, end = 16.dp, bottom = 8.dp),
        )
        ListItem(
            modifier = Modifier.stonechatTestTag(StonechatPrivacyTestTag.HIDE_IN_RECENTS),
            content = { Text(stringResource(R.string.stonechat_privacy_hide_in_recents)) },
            supportingContent = {
                Text(
                    stringResource(
                        if (state.isHideInRecentsForced) R.string.stonechat_privacy_hide_in_recents_forced else R.string.stonechat_privacy_hide_in_recents_subtitle
                    )
                )
            },
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.VisibilityOff())),
            trailingContent = ListItemContent.Switch(checked = state.hideInRecents, enabled = !state.isHideInRecentsForced),
            enabled = !state.isHideInRecentsForced,
            onClick = { state.eventSink(PrivacyEvent.SetHideInRecents(!state.hideInRecents)) },
        )
        HorizontalDivider()
        ListItem(
            modifier = Modifier.stonechatTestTag(StonechatPrivacyTestTag.BLOCKED_USERS),
            content = { Text(stringResource(R.string.stonechat_privacy_blocked_users)) },
            supportingContent = { Text(stringResource(R.string.stonechat_privacy_blocked_users_subtitle)) },
            leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Block())),
            onClick = onBlockedUsersClick,
        )
        if (state.canManageAccount) {
            ListItem(
                modifier = Modifier.stonechatTestTag(StonechatPrivacyTestTag.MANAGE_ACCOUNT),
                content = { Text(stringResource(R.string.stonechat_privacy_manage_account)) },
                supportingContent = { Text(stringResource(R.string.stonechat_privacy_manage_account_subtitle)) },
                leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.UserProfile())),
                trailingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.PopOut())),
                onClick = onManageAccountClick,
            )
        }
    }
    if (state.showAutoLockDialog) {
        val options = AutoLock.entries
        SingleSelectionDialog(
            title = stringResource(R.string.stonechat_privacy_auto_lock),
            subtitle = stringResource(R.string.stonechat_privacy_auto_lock_subtitle),
            options = options.map { ListOption(title = stringResource(it.labelRes())) }.toImmutableList(),
            initialSelection = options.indexOf(state.autoLock),
            onSelectOption = { index -> state.eventSink(PrivacyEvent.SetAutoLock(options[index])) },
            onDismissRequest = { state.eventSink(PrivacyEvent.DismissAutoLockDialog) },
        )
    }
}

@StringRes
internal fun AutoLock.labelRes(): Int = when (this) {
    AutoLock.Immediately -> R.string.stonechat_privacy_auto_lock_immediately
    AutoLock.Seconds30 -> R.string.stonechat_privacy_auto_lock_30_seconds
    AutoLock.Minute1 -> R.string.stonechat_privacy_auto_lock_1_minute
    AutoLock.Minutes2 -> R.string.stonechat_privacy_auto_lock_2_minutes
    AutoLock.Minutes5 -> R.string.stonechat_privacy_auto_lock_5_minutes
    AutoLock.Minutes15 -> R.string.stonechat_privacy_auto_lock_15_minutes
    AutoLock.Hour1 -> R.string.stonechat_privacy_auto_lock_1_hour
}

@PreviewsDayNight
@Composable
internal fun PrivacyViewPreview(@PreviewParameter(PrivacyStateProvider::class) state: PrivacyState) = ElementPreview {
    PrivacyView(
        state = state,
        onBackClick = {},
        onVerificationClick = {},
        onAppLockClick = {},
        onBlockedUsersClick = {},
        onManageAccountClick = {},
    )
}
