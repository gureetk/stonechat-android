/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.components

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ca.gureet.stonechat.features.inbox.impl.model.InboxPreview
import ca.gureet.stonechat.features.inbox.impl.model.InboxRow
import ca.gureet.stonechat.features.inbox.impl.ui.StonechatInboxTestTag
import ca.gureet.stonechat.features.inbox.impl.ui.stonechatInboxTestTag
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.core.extensions.toSafeLength
import io.element.android.libraries.designsystem.atomic.atoms.PlaceholderAtom
import io.element.android.libraries.designsystem.atomic.atoms.UnreadIndicatorAtom
import io.element.android.libraries.designsystem.atomic.molecules.InviteButtonsRowMolecule
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.placeholderBackground
import io.element.android.libraries.designsystem.theme.roomListRoomMessage
import io.element.android.libraries.designsystem.theme.roomListRoomName
import io.element.android.libraries.matrix.ui.components.InviteSenderView
import io.element.android.libraries.ui.strings.CommonStrings

// Sizes from the inbox mockup (brief M5, "The look").
internal val INBOX_ROW_HEIGHT = 72.dp
private val ROW_SIDE_PADDING = 16.dp
private val AVATAR_TEXT_GAP = 14.dp

/** A chat: avatar, name and preview, then the time with the unread or muted mark under it. Tapping opens it. */
@Composable
internal fun ChatRow(
    row: InboxRow,
    onClick: (InboxRow) -> Unit,
    modifier: Modifier = Modifier,
    // M7: opens the row's sheet (the Network item).
    onLongClick: ((InboxRow) -> Unit)? = null,
) {
    val isHighlighted = row.unread.isHighlighted
    Row(
        modifier = modifier
            .stonechatInboxTestTag(StonechatInboxTestTag.ROW)
            .fillMaxWidth()
            .height(INBOX_ROW_HEIGHT)
            .combinedClickable(
                onClick = { onClick(row) },
                onLongClick = onLongClick?.let { { it(row) } },
            )
            .padding(horizontal = ROW_SIDE_PADDING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowAvatar(row = row, hideImage = false)
        Spacer(modifier = Modifier.width(AVATAR_TEXT_GAP))
        Column(modifier = Modifier.weight(1f)) {
            RowName(name = row.name)
            PreviewLine(preview = row.preview, isHighlighted = isHighlighted)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = row.time,
                maxLines = 1,
                style = if (isHighlighted) ElementTheme.typography.fontBodySmMedium else ElementTheme.typography.fontBodySmRegular,
                color = if (isHighlighted) ElementTheme.colors.textActionAccent else ElementTheme.colors.textSecondary,
            )
            Row(
                modifier = Modifier.height(18.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (row.isMuted) {
                    Icon(
                        modifier = Modifier.size(16.dp),
                        imageVector = CompoundIcons.NotificationsOffSolid(),
                        contentDescription = stringResource(CommonStrings.a11y_notifications_muted),
                        tint = ElementTheme.colors.iconTertiary,
                    )
                }
                UnreadIndicatorAtom(
                    count = row.unread.indicatorCount,
                    color = if (row.unread.isIndicatorAccent) ElementTheme.colors.textActionAccent else ElementTheme.colors.iconQuaternary,
                    contentDescription = stringResource(CommonStrings.a11y_notifications_new_messages),
                )
            }
        }
    }
}

/** An invite: the inviter and Accept and Decline. Not tappable as a chat. */
@Composable
internal fun InviteRow(
    row: InboxRow,
    hideAvatarImage: Boolean,
    onAcceptClick: (InboxRow) -> Unit,
    onDeclineClick: (InboxRow) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .stonechatInboxTestTag(StonechatInboxTestTag.ROW)
            .fillMaxWidth()
            .heightIn(min = INBOX_ROW_HEIGHT)
            .padding(horizontal = ROW_SIDE_PADDING, vertical = 12.dp),
    ) {
        RowAvatar(row = row, hideImage = hideAvatarImage)
        Spacer(modifier = Modifier.width(AVATAR_TEXT_GAP))
        Column(modifier = Modifier.weight(1f)) {
            RowName(name = row.name)
            val sender = row.inviteSender
            if (row.isDm) {
                // Element shows the inviter's Matrix ID under the name of a direct chat invite.
                sender?.userId?.value?.let { userId ->
                    Text(
                        text = userId,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = ElementTheme.typography.fontBodyMdRegular,
                        color = ElementTheme.colors.roomListRoomMessage,
                    )
                }
            } else if (sender != null) {
                Spacer(modifier = Modifier.height(4.dp))
                InviteSenderView(
                    modifier = Modifier.fillMaxWidth(),
                    inviteSender = sender,
                    hideAvatarImage = hideAvatarImage,
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            InviteButtonsRowMolecule(
                onAcceptClick = { onAcceptClick(row) },
                onDeclineClick = { onDeclineClick(row) },
            )
        }
    }
}

/** A grey stand-in row shown until the first page of chats arrives. */
@Composable
internal fun PlaceholderRow(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(INBOX_ROW_HEIGHT)
            .padding(horizontal = ROW_SIDE_PADDING),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(AvatarSize.RoomListItem.dp)
                .background(color = ElementTheme.colors.placeholderBackground, shape = CircleShape)
        )
        Spacer(modifier = Modifier.width(AVATAR_TEXT_GAP))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlaceholderAtom(width = 96.dp, height = 8.dp)
                Spacer(modifier = Modifier.weight(1f))
                PlaceholderAtom(width = 28.dp, height = 6.dp)
            }
            PlaceholderAtom(width = 160.dp, height = 7.dp)
        }
    }
}

@Composable
private fun RowAvatar(row: InboxRow, hideImage: Boolean) {
    Box {
        Avatar(
            avatarData = row.avatarData,
            avatarType = if (row.isSpace) {
                AvatarType.Space(isTombstoned = row.isTombstoned)
            } else {
                AvatarType.Room(heroes = row.heroes, isTombstoned = row.isTombstoned)
            },
            hideImage = hideImage,
        )
        // M7: the badge's outer edge sits 2 dp outside the avatar, as in the mockup (right: -2px, bottom: -2px).
        row.network?.let { network ->
            NetworkBadge(
                network = network,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 2.dp, y = 2.dp),
            )
        }
    }
}

/** Names keep one weight whether the chat is read or not. */
@Composable
private fun RowName(name: String?) {
    Text(
        text = name?.toSafeLength(ellipsize = true) ?: stringResource(CommonStrings.common_no_room_name),
        fontStyle = FontStyle.Italic.takeIf { name == null },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = ElementTheme.typography.fontBodyLgMedium,
        color = ElementTheme.colors.roomListRoomName,
    )
}

@Composable
private fun PreviewLine(preview: InboxPreview, isHighlighted: Boolean) {
    val textColor = if (isHighlighted) ElementTheme.colors.textPrimary else ElementTheme.colors.roomListRoomMessage
    Row(verticalAlignment = Alignment.CenterVertically) {
        when (preview) {
            InboxPreview.Failed -> {
                Icon(
                    modifier = Modifier.size(16.dp),
                    imageVector = CompoundIcons.ErrorSolid(),
                    contentDescription = null,
                    tint = ElementTheme.colors.iconCriticalPrimary,
                )
                Spacer(modifier = Modifier.width(6.dp))
                PreviewText(text = stringResource(CommonStrings.common_message_failed_to_send), color = ElementTheme.colors.textCriticalPrimary)
            }
            is InboxPreview.Sending -> {
                Icon(
                    modifier = Modifier.size(16.dp),
                    imageVector = CompoundIcons.Time(),
                    contentDescription = stringResource(CommonStrings.common_sending),
                    tint = ElementTheme.colors.iconTertiary,
                )
                Spacer(modifier = Modifier.width(6.dp))
                PreviewText(text = preview.text, color = textColor)
            }
            is InboxPreview.Synced -> PreviewText(text = preview.text, color = textColor)
            InboxPreview.None -> PreviewText(text = null, color = textColor)
        }
    }
}

@Composable
private fun PreviewText(text: CharSequence?, color: Color) {
    Text(
        text = text as? AnnotatedString ?: AnnotatedString(text?.toString().orEmpty()),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = ElementTheme.typography.fontBodyMdRegular,
        color = color,
    )
}
