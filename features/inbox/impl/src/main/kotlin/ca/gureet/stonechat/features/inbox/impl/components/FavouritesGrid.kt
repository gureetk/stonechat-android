/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import androidx.compose.ui.unit.dp
import ca.gureet.stonechat.features.inbox.impl.model.InboxRow
import ca.gureet.stonechat.features.inbox.impl.previewFavourites
import ca.gureet.stonechat.features.inbox.impl.ui.StonechatInboxTestTag
import ca.gureet.stonechat.features.inbox.impl.ui.stonechatInboxTestTag
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.designsystem.atomic.atoms.UnreadIndicatorAtom
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.collections.immutable.ImmutableList

private const val FAVOURITES_PER_ROW = 4
internal val FAVOURITE_AVATAR_SIZE = 60.dp

// A cell is wider than its avatar so the label has room. The grid's side padding plus half the difference is the
// screen's 16 dp margin, so the outer avatars line up with the rows' avatars (brief: "outer avatars aligned to the
// 16 dp margins").
private val CELL_WIDTH = 76.dp
private val GRID_SIDE_PADDING = 16.dp - (CELL_WIDTH - FAVOURITE_AVATAR_SIZE) / 2

// The dot is 10 dp with a 2 dp ring in the canvas colour; the border is drawn inside the size.
private val DOT_RING = 2.dp
private val DOT_SIZE = 10.dp + DOT_RING * 2

/**
 * M8a: the favourites grid: up to eight chats, four to a row, directly on the background. Each has a 60 dp avatar, the
 * network badge (M7's, at the avatar's bottom right), an unread dot at the top right while the chat is highlighted, and
 * a 12 sp label, medium and bright when unread, regular and secondary when read. A row with fewer than four keeps the
 * four slots, so a chat stays in its column. Tap opens the chat, long press opens the row's sheet.
 */
@Composable
internal fun FavouritesGrid(
    favourites: ImmutableList<InboxRow>,
    onClick: (RoomId) -> Unit,
    onLongClick: (RoomId) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .stonechatInboxTestTag(StonechatInboxTestTag.FAVOURITES)
            .fillMaxWidth()
            .padding(horizontal = GRID_SIDE_PADDING, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        favourites.chunked(FAVOURITES_PER_ROW).forEach { line ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                repeat(FAVOURITES_PER_ROW) { index ->
                    val row = line.getOrNull(index)
                    if (row == null) {
                        Spacer(modifier = Modifier.width(CELL_WIDTH))
                    } else {
                        FavouriteCell(row = row, onClick = onClick, onLongClick = onLongClick)
                    }
                }
            }
        }
    }
}

@Composable
private fun FavouriteCell(
    row: InboxRow,
    onClick: (RoomId) -> Unit,
    onLongClick: (RoomId) -> Unit,
) {
    val isUnread = row.unread.isHighlighted
    Column(
        modifier = Modifier
            .stonechatInboxTestTag(StonechatInboxTestTag.FAVOURITE)
            .width(CELL_WIDTH)
            .combinedClickable(
                onClick = { onClick(row.roomId) },
                onLongClick = { onLongClick(row.roomId) },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(modifier = Modifier.size(FAVOURITE_AVATAR_SIZE)) {
            Avatar(
                avatarData = row.avatarData,
                avatarType = AvatarType.Room(heroes = row.heroes, isTombstoned = row.isTombstoned),
                forcedAvatarSize = FAVOURITE_AVATAR_SIZE,
            )
            if (isUnread) {
                UnreadIndicatorAtom(
                    count = 0,
                    dotIndicatorSize = DOT_SIZE,
                    color = ElementTheme.colors.textActionAccent,
                    border = BorderStroke(DOT_RING, ElementTheme.colors.bgCanvasDefault),
                    contentDescription = stringResource(CommonStrings.a11y_notifications_new_messages),
                    modifier = Modifier.align(Alignment.TopEnd),
                )
            }
            row.network?.let { network ->
                NetworkBadge(
                    network = network,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 2.dp, y = 2.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = row.name ?: stringResource(CommonStrings.common_no_room_name),
            fontStyle = FontStyle.Italic.takeIf { row.name == null },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            style = if (isUnread) ElementTheme.typography.fontBodySmMedium else ElementTheme.typography.fontBodySmRegular,
            color = if (isUnread) ElementTheme.colors.textPrimary else ElementTheme.colors.textSecondary,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

internal class FavouritesGridProvider : PreviewParameterProvider<Int> {
    override val values: Sequence<Int> = sequenceOf(1, 4, 8)
}

/** 0: one favourite, 1: four, 2: eight. Unread ones (with the dot) and badges are among them. */
@PreviewsDayNight
@Composable
internal fun FavouritesGridPreview(@PreviewParameter(FavouritesGridProvider::class) count: Int) = ElementPreview {
    FavouritesGrid(favourites = previewFavourites(count), onClick = {}, onLongClick = {})
}
