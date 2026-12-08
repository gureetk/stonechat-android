/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.components

import ca.gureet.stonechat.features.inbox.impl.InboxEvent
import ca.gureet.stonechat.features.inbox.impl.actions.InboxSwipe
import ca.gureet.stonechat.features.inbox.impl.aPreviewRowMenu
import ca.gureet.stonechat.features.inbox.impl.anInboxRow
import ca.gureet.stonechat.features.inbox.impl.model.InboxUnread
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import org.junit.Test

/** M8b: the sheet's items for each kind of chat, the events they send, and the swipe's event. */
class InboxRowMenuItemsTest {
    private val roomId = RoomId("!room21:example.org")

    @Test
    fun `a read chat offers mark as unread, favourite, mute, network and leave`() {
        val menu = aPreviewRowMenu(network = null, source = null)
        assertThat(menu.items()).containsExactly(
            InboxRowMenuItem.MarkAsUnread,
            InboxRowMenuItem.Favourite,
            InboxRowMenuItem.Mute,
            InboxRowMenuItem.Network,
            InboxRowMenuItem.Leave,
        ).inOrder()
    }

    @Test
    fun `an unread favourite with a detected network offers mark as read and detect again`() {
        val menu = aPreviewRowMenu(hasNewContent = true, isFavorite = true)
        assertThat(menu.items()).containsExactly(
            InboxRowMenuItem.MarkAsRead,
            InboxRowMenuItem.Favourite,
            InboxRowMenuItem.Mute,
            InboxRowMenuItem.Network,
            InboxRowMenuItem.DetectAgain,
            InboxRowMenuItem.Leave,
        ).inOrder()
        // The switch turns the favourite off.
        assertThat(menu.eventFor(InboxRowMenuItem.Favourite)).isEqualTo(InboxEvent.SetFavourite(roomId, isFavourite = false))
    }

    @Test
    fun `a muted chat offers unmute`() {
        val menu = aPreviewRowMenu(isMuted = true, isDm = true)
        assertThat(menu.items()).contains(InboxRowMenuItem.Unmute)
        assertThat(menu.items()).doesNotContain(InboxRowMenuItem.Mute)
        assertThat(menu.eventFor(InboxRowMenuItem.Unmute)).isEqualTo(InboxEvent.SetMuted(roomId, isMuted = false))
    }

    @Test
    fun `each item sends its event, and the network item opens the choice instead`() {
        val menu = aPreviewRowMenu()
        assertThat(menu.eventFor(InboxRowMenuItem.MarkAsRead)).isEqualTo(InboxEvent.MarkAsRead(roomId))
        assertThat(menu.eventFor(InboxRowMenuItem.MarkAsUnread)).isEqualTo(InboxEvent.MarkAsUnread(roomId))
        assertThat(menu.eventFor(InboxRowMenuItem.Favourite)).isEqualTo(InboxEvent.SetFavourite(roomId, isFavourite = true))
        assertThat(menu.eventFor(InboxRowMenuItem.Mute)).isEqualTo(InboxEvent.SetMuted(roomId, isMuted = true))
        assertThat(menu.eventFor(InboxRowMenuItem.DetectAgain)).isEqualTo(InboxEvent.DetectAgain(roomId))
        assertThat(menu.eventFor(InboxRowMenuItem.Leave)).isEqualTo(InboxEvent.LeaveRoom(roomId, needsConfirmation = true))
        assertThat(menu.eventFor(InboxRowMenuItem.Network)).isNull()
    }

    @Test
    fun `the swipe sends the sheet's own read event`() {
        val unread = anInboxRow(id = 21, name = "Book club", unread = InboxUnread(isHighlighted = true, indicatorCount = 2, isIndicatorAccent = true))
        val read = anInboxRow(id = 21, name = "Book club")
        assertThat(unread.hasNewContent).isTrue()
        assertThat(read.hasNewContent).isFalse()
        val unreadMenu = aPreviewRowMenu(hasNewContent = true)
        val readMenu = aPreviewRowMenu(hasNewContent = false)
        assertThat(InboxSwipe.eventFor(unread)).isEqualTo(unreadMenu.eventFor(unreadMenu.items().first()))
        assertThat(InboxSwipe.eventFor(read)).isEqualTo(readMenu.eventFor(readMenu.items().first()))
        assertThat(InboxSwipe.eventFor(unread)).isEqualTo(InboxEvent.MarkAsRead(roomId))
        assertThat(InboxSwipe.eventFor(read)).isEqualTo(InboxEvent.MarkAsUnread(roomId))
    }
}
