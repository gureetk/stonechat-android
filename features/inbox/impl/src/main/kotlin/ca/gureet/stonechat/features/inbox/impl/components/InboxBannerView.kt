/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.components

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import ca.gureet.stonechat.features.inbox.impl.R
import ca.gureet.stonechat.features.inbox.impl.model.InboxBanner
import ca.gureet.stonechat.features.inbox.impl.ui.StonechatInboxTestTag
import ca.gureet.stonechat.features.inbox.impl.ui.stonechatInboxTestTag
import io.element.android.libraries.designsystem.components.Announcement
import io.element.android.libraries.designsystem.components.AnnouncementType
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.ui.strings.CommonStrings

/**
 * M8a: the banner at the top of the inbox: Element's `Announcement`, as Element's room list banners are, with
 * Stonechat's own strings. The padding is Element's `roomListBannerPadding` (16 dp sides, 8 dp above and below).
 * The offline banner is informative: no button and no close.
 */
@Composable
internal fun InboxBannerView(
    banner: InboxBanner,
    onActionClick: (InboxBanner) -> Unit,
    onDismissClick: (InboxBanner) -> Unit,
    modifier: Modifier = Modifier,
) {
    val texts = banner.texts()
    Announcement(
        modifier = modifier
            .stonechatInboxTestTag(StonechatInboxTestTag.BANNER)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        title = texts.title,
        description = texts.description,
        type = when (banner) {
            InboxBanner.OFFLINE -> AnnouncementType.Informative(isCritical = false)
            else -> AnnouncementType.Actionable(
                actionText = texts.action.orEmpty(),
                onActionClick = { onActionClick(banner) },
                onDismissClick = { onDismissClick(banner) },
            )
        },
    )
}

private data class BannerTexts(val title: String, val description: String?, val action: String?)

@Composable
private fun InboxBanner.texts(): BannerTexts = when (this) {
    InboxBanner.OFFLINE -> BannerTexts(
        title = stringResource(R.string.stonechat_inbox_banner_offline_title),
        description = stringResource(R.string.stonechat_inbox_banner_offline_description),
        action = null,
    )
    InboxBanner.CONFIRM_RECOVERY_KEY -> BannerTexts(
        title = stringResource(R.string.stonechat_inbox_banner_confirm_recovery_title),
        description = stringResource(R.string.stonechat_inbox_banner_confirm_recovery_description),
        action = stringResource(CommonStrings.action_continue),
    )
    InboxBanner.SET_UP_RECOVERY -> BannerTexts(
        title = stringResource(R.string.stonechat_inbox_banner_set_up_recovery_title),
        description = stringResource(R.string.stonechat_inbox_banner_set_up_recovery_description),
        action = stringResource(R.string.stonechat_inbox_banner_set_up_recovery_action),
    )
    InboxBanner.FULL_SCREEN_INTENT -> BannerTexts(
        title = stringResource(R.string.stonechat_inbox_banner_full_screen_title),
        description = stringResource(R.string.stonechat_inbox_banner_full_screen_description),
        action = stringResource(CommonStrings.action_continue),
    )
    InboxBanner.BATTERY_OPTIMIZATION -> BannerTexts(
        title = stringResource(R.string.stonechat_inbox_banner_battery_title),
        description = stringResource(R.string.stonechat_inbox_banner_battery_description),
        action = stringResource(R.string.stonechat_inbox_banner_battery_action),
    )
    InboxBanner.PUSH_NOT_SET_UP -> BannerTexts(
        title = stringResource(R.string.stonechat_inbox_banner_push_not_set_up_title),
        description = stringResource(R.string.stonechat_inbox_banner_push_not_set_up_description),
        action = stringResource(R.string.stonechat_inbox_banner_push_action),
    )
    InboxBanner.PUSH_NOTIFICATIONS_OFF -> BannerTexts(
        title = stringResource(R.string.stonechat_inbox_banner_push_off_title),
        description = stringResource(R.string.stonechat_inbox_banner_push_off_description),
        action = stringResource(R.string.stonechat_inbox_banner_push_action),
    )
    InboxBanner.PUSH_DISTRIBUTOR_GONE -> BannerTexts(
        title = stringResource(R.string.stonechat_inbox_banner_push_gone_title),
        description = stringResource(R.string.stonechat_inbox_banner_push_gone_description),
        action = stringResource(R.string.stonechat_inbox_banner_push_action),
    )
}

internal class InboxBannerProvider : PreviewParameterProvider<InboxBanner> {
    override val values: Sequence<InboxBanner> = InboxBanner.entries.asSequence()
}

/** One image per banner: 0 offline, 1 confirm the recovery key, 2 set up recovery, 3 full screen intent, 4 battery, 5 to 7 push (M14). */
@PreviewsDayNight
@Composable
internal fun InboxBannerViewPreview(@PreviewParameter(InboxBannerProvider::class) banner: InboxBanner) = ElementPreview {
    InboxBannerView(banner = banner, onActionClick = {}, onDismissClick = {})
}
