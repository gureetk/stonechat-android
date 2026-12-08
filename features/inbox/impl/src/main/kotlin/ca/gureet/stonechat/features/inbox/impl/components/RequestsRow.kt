/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ca.gureet.stonechat.features.inbox.impl.InboxRequests
import ca.gureet.stonechat.features.inbox.impl.R
import ca.gureet.stonechat.features.inbox.impl.ui.StonechatInboxTestTag
import ca.gureet.stonechat.features.inbox.impl.ui.stonechatInboxTestTag
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.atomic.atoms.UnreadIndicatorAtom
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text

private val REQUESTS_ROW_HEIGHT = 56.dp
private val REQUESTS_ICON_CIRCLE = 40.dp

/**
 * M8a: the Requests row above the favourites: an icon where the chats have their avatar (so "Requests" lines up with
 * the chats' names), the word, the count, an accent dot while any invite is unseen, and a chevron. 56 dp high.
 */
@Composable
internal fun RequestsRow(
    requests: InboxRequests,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .stonechatInboxTestTag(StonechatInboxTestTag.REQUESTS_ROW)
            .fillMaxWidth()
            .height(REQUESTS_ROW_HEIGHT)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.width(AvatarSize.RoomListItem.dp), contentAlignment = Alignment.Center) {
            Box(
                modifier = Modifier
                    .size(REQUESTS_ICON_CIRCLE)
                    .background(color = ElementTheme.colors.bgSubtleSecondary, shape = CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = CompoundIcons.UserAdd(),
                    contentDescription = null,
                    tint = ElementTheme.colors.iconSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = stringResource(R.string.stonechat_inbox_requests),
            modifier = Modifier.weight(1f),
            maxLines = 1,
            style = ElementTheme.typography.fontBodyLgMedium,
            color = ElementTheme.colors.textPrimary,
        )
        if (requests.hasUnseen) {
            UnreadIndicatorAtom(
                count = 0,
                dotIndicatorSize = 10.dp,
                color = ElementTheme.colors.textActionAccent,
                contentDescription = stringResource(R.string.stonechat_inbox_requests_new),
                modifier = Modifier.stonechatInboxTestTag(StonechatInboxTestTag.REQUESTS_UNSEEN),
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = requests.count.toString(),
            style = ElementTheme.typography.fontBodyMdRegular,
            color = ElementTheme.colors.textSecondary,
        )
        Spacer(modifier = Modifier.width(4.dp))
        Icon(
            imageVector = CompoundIcons.ChevronRight(),
            contentDescription = null,
            tint = ElementTheme.colors.iconTertiary,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** The row with an unseen invite (the dot), then with every invite seen. */
@PreviewsDayNight
@Composable
internal fun RequestsRowPreview() = ElementPreview {
    Column {
        RequestsRow(requests = InboxRequests(count = 3, hasUnseen = true), onClick = {})
        RequestsRow(requests = InboxRequests(count = 12, hasUnseen = false), onClick = {})
    }
}
