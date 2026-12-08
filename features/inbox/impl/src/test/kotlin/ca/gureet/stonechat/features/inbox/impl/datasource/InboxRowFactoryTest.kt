/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.datasource

import ca.gureet.stonechat.features.inbox.impl.model.InboxPreview
import ca.gureet.stonechat.features.inbox.impl.model.InboxRowKind
import ca.gureet.stonechat.features.inbox.impl.model.InboxUnread
import com.google.common.truth.Truth.assertThat
import io.element.android.features.invite.api.toInviteData
import io.element.android.libraries.dateformatter.test.FakeDateFormatter
import io.element.android.libraries.eventformatter.test.FakeRoomLatestEventFormatter
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.room.RoomInfo
import io.element.android.libraries.matrix.api.room.RoomNotificationMode
import io.element.android.libraries.matrix.api.roomlist.LatestEventValue
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.room.aLocalLatestEvent
import io.element.android.libraries.matrix.test.room.aRemoteLatestEvent
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.room.aRoomMember
import io.element.android.libraries.matrix.test.room.aRoomSummary
import org.junit.Test

class InboxRowFactoryTest {
    private val eventFormatter = FakeRoomLatestEventFormatter().apply { givenFormatResult("Hello") }
    private val factory = InboxRowFactory(
        dateFormatter = FakeDateFormatter(),
        roomLatestEventFormatter = eventFormatter,
    )

    private fun rowFor(info: RoomInfo, latestEvent: LatestEventValue = aRemoteLatestEvent(timestamp = 42L)) =
        factory.create(aRoomSummary(info = info, latestEventValue = latestEvent))

    @Test
    fun `a joined chat has its name, time and preview`() {
        val row = rowFor(aRoomInfo(id = A_ROOM_ID, name = "Book club"))
        assertThat(row.roomId).isEqualTo(A_ROOM_ID)
        assertThat(row.kind).isEqualTo(InboxRowKind.CHAT)
        assertThat(row.name).isEqualTo("Book club")
        // FakeDateFormatter prints its arguments: the latest event's time, TimeOrDate, relative.
        assertThat(row.time).isEqualTo("42 TimeOrDate true")
        assertThat(row.preview).isEqualTo(InboxPreview.Synced("Hello"))
        assertThat(row.inviteData).isNull()
        assertThat(row.inviteSender).isNull()
    }

    @Test
    fun `the preview leaves out the sender in a two-person room, as in Element`() {
        rowFor(aRoomInfo(isDm = false, activeMembersCount = 2))
        assertThat(eventFormatter.lastIsDmRoom).isTrue()
        rowFor(aRoomInfo(isDm = false, activeMembersCount = 5))
        assertThat(eventFormatter.lastIsDmRoom).isFalse()
        rowFor(aRoomInfo(isDm = true, activeMembersCount = 5))
        assertThat(eventFormatter.lastIsDmRoom).isTrue()
    }

    @Test
    fun `the latest event state follows Element`() {
        assertThat(rowFor(aRoomInfo(), aLocalLatestEvent(isSending = true)).preview).isEqualTo(InboxPreview.Sending("Hello"))
        assertThat(rowFor(aRoomInfo(), aLocalLatestEvent(isSending = false)).preview).isEqualTo(InboxPreview.Failed)
        assertThat(rowFor(aRoomInfo(), LatestEventValue.None).preview).isEqualTo(InboxPreview.None)
        val invite = LatestEventValue.RoomInvite(timestamp = 1L, inviterId = null, invitedProfile = aRemoteLatestEvent().senderProfile)
        assertThat(rowFor(aRoomInfo(), invite).preview).isEqualTo(InboxPreview.None)
    }

    @Test
    fun `an invite carries the inviter and the invite data, and no unread state`() {
        val inviter = aRoomMember(userId = UserId("@dana:example.org"), displayName = "Dana")
        val info = aRoomInfo(
            name = "Running group",
            currentUserMembership = CurrentUserMembership.INVITED,
            inviter = inviter,
            numUnreadMessages = 3,
            numUnreadNotifications = 3,
        )
        val row = rowFor(info)
        assertThat(row.kind).isEqualTo(InboxRowKind.INVITE)
        assertThat(row.inviteData).isEqualTo(info.toInviteData())
        assertThat(row.inviteSender?.userId).isEqualTo(inviter.userId)
        assertThat(row.inviteSender?.displayName).isEqualTo("Dana")
        assertThat(row.time).isEmpty()
        assertThat(row.preview).isEqualTo(InboxPreview.None)
        assertThat(row.unread).isEqualTo(InboxUnread.NONE)
    }

    @Test
    fun `a knocked room is a row with no time and no preview`() {
        val row = rowFor(aRoomInfo(currentUserMembership = CurrentUserMembership.KNOCKED))
        assertThat(row.kind).isEqualTo(InboxRowKind.KNOCKED)
        assertThat(row.time).isEmpty()
        assertThat(row.preview).isEqualTo(InboxPreview.None)
        assertThat(row.inviteData).isNull()
    }

    @Test
    fun `direct chat, space and no-name flags are kept`() {
        assertThat(rowFor(aRoomInfo(isDm = true)).isDm).isTrue()
        assertThat(rowFor(aRoomInfo(isSpace = true)).isSpace).isTrue()
        assertThat(rowFor(aRoomInfo(name = null)).name).isNull()
    }

    @Test
    fun `unread notifications show a count in the accent colour`() {
        val row = rowFor(aRoomInfo(numUnreadNotifications = 3, numUnreadMessages = 5))
        assertThat(row.unread).isEqualTo(InboxUnread(isHighlighted = true, indicatorCount = 3, isIndicatorAccent = true))
        assertThat(row.isMuted).isFalse()
    }

    @Test
    fun `unread messages without notifications show a quiet dot`() {
        val row = rowFor(aRoomInfo(numUnreadMessages = 2))
        assertThat(row.unread).isEqualTo(InboxUnread(isHighlighted = false, indicatorCount = 0, isIndicatorAccent = false))
    }

    @Test
    fun `a muted chat ignores its notifications and shows a quiet dot for unread messages`() {
        val row = rowFor(
            aRoomInfo(
                userDefinedNotificationMode = RoomNotificationMode.MUTE,
                numUnreadNotifications = 3,
                numUnreadMessages = 3,
            )
        )
        assertThat(row.isMuted).isTrue()
        assertThat(row.unread).isEqualTo(InboxUnread(isHighlighted = false, indicatorCount = 0, isIndicatorAccent = false))
    }

    @Test
    fun `a chat only marked unread is highlighted with no dot, as in Element`() {
        val row = rowFor(aRoomInfo(isMarkedUnread = true))
        assertThat(row.unread).isEqualTo(InboxUnread(isHighlighted = true, indicatorCount = null, isIndicatorAccent = true))
    }

    @Test
    fun `a muted chat marked unread is still highlighted, as in Element`() {
        val row = rowFor(aRoomInfo(isMarkedUnread = true, userDefinedNotificationMode = RoomNotificationMode.MUTE))
        assertThat(row.unread.isHighlighted).isTrue()
        assertThat(row.isMuted).isTrue()
    }

    @Test
    fun `an unread mention without notifications is highlighted with no indicator`() {
        val row = rowFor(aRoomInfo(numUnreadMentions = 1))
        assertThat(row.unread).isEqualTo(InboxUnread(isHighlighted = true, indicatorCount = null, isIndicatorAccent = true))
    }

    @Test
    fun `a read chat has no unread state`() {
        assertThat(rowFor(aRoomInfo()).unread).isEqualTo(InboxUnread.NONE)
    }

    @Test
    fun `M8b - new content is Element's hasNewContent, so the sheet and the swipe pick read or unread as Element does`() {
        assertThat(rowFor(aRoomInfo()).hasNewContent).isFalse()
        assertThat(rowFor(aRoomInfo(numUnreadMessages = 1)).hasNewContent).isTrue()
        assertThat(rowFor(aRoomInfo(numUnreadNotifications = 1)).hasNewContent).isTrue()
        assertThat(rowFor(aRoomInfo(numUnreadMentions = 1)).hasNewContent).isTrue()
        assertThat(rowFor(aRoomInfo(isMarkedUnread = true)).hasNewContent).isTrue()
        // A muted chat with messages has new content too (Element offers "Mark as read").
        assertThat(rowFor(aRoomInfo(numUnreadMessages = 3, userDefinedNotificationMode = RoomNotificationMode.MUTE)).hasNewContent).isTrue()
    }
}
