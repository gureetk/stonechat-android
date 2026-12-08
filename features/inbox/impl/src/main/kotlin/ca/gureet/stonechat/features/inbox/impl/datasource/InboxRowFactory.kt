/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.datasource

import ca.gureet.stonechat.features.inbox.impl.model.InboxPreview
import ca.gureet.stonechat.features.inbox.impl.model.InboxRow
import ca.gureet.stonechat.features.inbox.impl.model.InboxRowKind
import ca.gureet.stonechat.features.inbox.impl.model.InboxUnread
import dev.zacsweers.metro.Inject
import io.element.android.features.invite.api.toInviteData
import io.element.android.libraries.dateformatter.api.DateFormatter
import io.element.android.libraries.dateformatter.api.DateFormatterMode
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.eventformatter.api.RoomLatestEventFormatter
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.room.RoomInfo
import io.element.android.libraries.matrix.api.roomlist.LatestEventValue
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.matrix.ui.model.getAvatarData
import io.element.android.libraries.matrix.ui.model.toInviteSender
import kotlinx.collections.immutable.toImmutableList

/**
 * Turns a [RoomSummary] into the [InboxRow] the list draws. A plain function of its input and the two formatters,
 * with no state, so it can run off the main thread and later milestones can add to it without restructuring
 * (M7: the network badge and the rule that hides bridge bot rooms).
 *
 * Membership, latest event and preview text follow Element's `RoomListRoomSummaryFactory` (features/home/impl).
 */
@Inject
class InboxRowFactory(
    private val dateFormatter: DateFormatter,
    private val roomLatestEventFormatter: RoomLatestEventFormatter,
) {
    fun create(summary: RoomSummary): InboxRow {
        val info = summary.info
        val kind = when (info.currentUserMembership) {
            CurrentUserMembership.INVITED -> InboxRowKind.INVITE
            CurrentUserMembership.KNOCKED -> InboxRowKind.KNOCKED
            else -> InboxRowKind.CHAT
        }
        val isChat = kind == InboxRowKind.CHAT
        return InboxRow(
            roomId = summary.roomId,
            kind = kind,
            name = info.name,
            avatarData = info.getAvatarData(size = AvatarSize.RoomListItem),
            heroes = info.heroes.map { it.getAvatarData(size = AvatarSize.RoomListItem) }.toImmutableList(),
            isSpace = info.isSpace,
            isTombstoned = info.successorRoom != null,
            isDm = info.isDm,
            time = if (isChat) {
                dateFormatter.format(
                    timestamp = summary.latestEventTimestamp,
                    mode = DateFormatterMode.TimeOrDate,
                    useRelative = true,
                )
            } else {
                ""
            },
            preview = if (isChat) preview(summary.latestEvent, info.hasOnlyTwoMembers()) else InboxPreview.None,
            unread = if (isChat) InboxUnreadRules.unread(info) else InboxUnread.NONE,
            isMuted = InboxUnreadRules.isMuted(info),
            inviteSender = if (kind == InboxRowKind.INVITE) info.inviter?.toInviteSender() else null,
            inviteData = if (kind == InboxRowKind.INVITE) info.toInviteData() else null,
            isDirect = info.isDirect,
            rawName = info.rawName,
            heroUserIds = info.heroes.map { it.userId }.toImmutableList(),
            isFavorite = info.isFavorite,
            hasNewContent = isChat && InboxUnreadRules.hasNewContent(info),
        )
    }

    // Element: RoomListRoomSummaryFactory.hasOnlyTwoMembers. In a two-person room the preview leaves out the sender's name.
    private fun RoomInfo.hasOnlyTwoMembers(): Boolean = isDm || activeMembersCount <= 2

    // Element: RoomListRoomSummaryFactory.computeLatestEvent.
    private fun preview(latestEvent: LatestEventValue, isDmRoom: Boolean): InboxPreview {
        return when (latestEvent) {
            is LatestEventValue.None -> InboxPreview.None
            is LatestEventValue.Local -> if (latestEvent.isSending) {
                InboxPreview.Sending(roomLatestEventFormatter.format(latestEvent, isDmRoom))
            } else {
                InboxPreview.Failed
            }
            is LatestEventValue.Remote -> InboxPreview.Synced(roomLatestEventFormatter.format(latestEvent, isDmRoom))
            is LatestEventValue.RoomInvite -> InboxPreview.None
        }
    }
}
