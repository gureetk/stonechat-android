/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import ca.gureet.stonechat.features.inbox.impl.model.InboxPreview
import ca.gureet.stonechat.features.inbox.impl.model.InboxRow
import ca.gureet.stonechat.features.inbox.impl.model.InboxRowKind
import ca.gureet.stonechat.features.inbox.impl.model.InboxUnread
import io.element.android.features.invite.api.InviteData
import io.element.android.features.invite.api.acceptdecline.anAcceptDeclineInviteState
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.ui.model.InviteSender
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

/**
 * Preview states: 0 loading, 1 empty, 2 and 3 the row kinds of M5 (split in two so each fits a phone screen),
 * 4 the first rows with the attention dot on the avatar button.
 */
class InboxStateProvider : PreviewParameterProvider<InboxState> {
    override val values: Sequence<InboxState>
        get() = sequenceOf(
            anInboxState(content = InboxContent.Loading),
            anInboxState(content = InboxContent.Empty),
            anInboxState(content = InboxContent.Rows(previewRowsCommon().toImmutableList())),
            anInboxState(content = InboxContent.Rows(previewRowsRare().toImmutableList())),
            anInboxState(content = InboxContent.Rows(previewRowsCommon().toImmutableList()), showAvatarIndicator = true),
        )
}

internal fun anInboxState(
    content: InboxContent = InboxContent.Rows(persistentListOf()),
    showAvatarIndicator: Boolean = false,
    hideInviteAvatars: Boolean = false,
) = InboxState(
    currentUser = MatrixUser(userId = UserId("@user:example.org"), displayName = "Sam"),
    showAvatarIndicator = showAvatarIndicator,
    content = content,
    hideInviteAvatars = hideInviteAvatars,
    acceptDeclineInviteState = anAcceptDeclineInviteState(),
    snackbarMessage = null,
    eventSink = {},
)

/** Read, unread with a count, unread messages only (dot), marked unread, muted with unread messages, a direct chat. */
internal fun previewRowsCommon(): List<InboxRow> = listOf(
    anInboxRow(id = 1, name = "Book club", preview = "Priya: See you on Thursday", time = "9:41 AM"),
    anInboxRow(
        id = 2,
        name = "Family",
        preview = "Dad: Photos from the weekend",
        time = "9:30 AM",
        unread = InboxUnread(isHighlighted = true, indicatorCount = 3, isIndicatorAccent = true),
    ),
    anInboxRow(
        id = 3,
        name = "Climbing",
        preview = "Lee: Anyone free tonight?",
        time = "8:12 AM",
        unread = InboxUnread(isHighlighted = false, indicatorCount = 0, isIndicatorAccent = false),
    ),
    anInboxRow(
        id = 4,
        name = "Project notes",
        preview = "You: Draft is in the shared folder",
        time = "Yesterday",
        unread = InboxUnread(isHighlighted = true, indicatorCount = null, isIndicatorAccent = true),
    ),
    anInboxRow(
        id = 5,
        name = "Neighbourhood",
        preview = "Jo: The market moved to Saturday",
        time = "Yesterday",
        isMuted = true,
        unread = InboxUnread(isHighlighted = false, indicatorCount = 0, isIndicatorAccent = false),
    ),
    anInboxRow(id = 6, name = "Alice", preview = "Sounds good!", time = "Mon", isDm = true),
)

/** A very long name and preview, a message being sent, one that failed, a direct invite and a group invite. */
internal fun previewRowsRare(): List<InboxRow> = listOf(
    anInboxRow(
        id = 7,
        name = "A chat with a very long name that does not fit on one line of the inbox",
        preview = "Morgan: A very long message that goes on and on and certainly does not fit on one line either",
        time = "12 Nov",
    ),
    anInboxRow(id = 8, name = "Bob", preview = InboxPreview.Sending("On my way"), time = "9:42 AM", isDm = true),
    anInboxRow(id = 9, name = "Weekend trip", preview = InboxPreview.Failed, time = "9:40 AM"),
    anInboxRow(id = 10, name = "Charlie", kind = InboxRowKind.INVITE, isDm = true, inviter = "Charlie"),
    anInboxRow(id = 11, name = "Running group", kind = InboxRowKind.INVITE, inviter = "Dana"),
)

internal fun anInboxRow(
    id: Int,
    name: String?,
    preview: String = "",
    time: String = "",
    kind: InboxRowKind = InboxRowKind.CHAT,
    isDm: Boolean = false,
    isMuted: Boolean = false,
    unread: InboxUnread = InboxUnread.NONE,
    inviter: String? = null,
) = anInboxRow(
    id = id,
    name = name,
    preview = if (preview.isEmpty()) InboxPreview.None else InboxPreview.Synced(preview),
    time = time,
    kind = kind,
    isDm = isDm,
    isMuted = isMuted,
    unread = unread,
    inviter = inviter,
)

internal fun anInboxRow(
    id: Int,
    name: String?,
    preview: InboxPreview,
    time: String = "",
    kind: InboxRowKind = InboxRowKind.CHAT,
    isDm: Boolean = false,
    isMuted: Boolean = false,
    unread: InboxUnread = InboxUnread.NONE,
    inviter: String? = null,
): InboxRow {
    val roomId = RoomId("!room$id:example.org")
    val inviterId = inviter?.let { UserId("@" + it.lowercase() + ":example.org") }
    return InboxRow(
        roomId = roomId,
        kind = kind,
        name = name,
        avatarData = AvatarData(id = roomId.value, name = name, size = AvatarSize.RoomListItem),
        heroes = persistentListOf(),
        isSpace = false,
        isTombstoned = false,
        isDm = isDm,
        time = time,
        preview = preview,
        unread = unread,
        isMuted = isMuted,
        inviteSender = inviterId?.let {
            InviteSender(
                userId = it,
                displayName = inviter,
                avatarData = AvatarData(id = it.value, name = inviter, size = AvatarSize.InviteSender),
                membershipChangeReason = null,
            )
        },
        inviteData = if (kind == InboxRowKind.INVITE) InviteData(roomId = roomId, roomName = name ?: roomId.value, isDm = isDm) else null,
    )
}
