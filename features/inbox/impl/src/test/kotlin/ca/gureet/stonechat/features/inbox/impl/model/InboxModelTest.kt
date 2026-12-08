/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.model

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.roomlist.RoomListFilter
import org.junit.Test

class InboxModelTest {
    private val room1 = RoomId("!one:example.org")
    private val room2 = RoomId("!two:example.org")

    @Test
    fun `the chips make one filter`() {
        val rooms = setOf(room1, room2)
        val identifiers = RoomListFilter.Identifiers(listOf(room1, room2))
        assertThat(InboxFilters.roomListFilter(InboxChipSelection(), rooms)).isEqualTo(RoomListFilter.all())
        assertThat(InboxFilters.roomListFilter(InboxChipSelection(unread = true), rooms)).isEqualTo(RoomListFilter.Unread)
        assertThat(InboxFilters.roomListFilter(InboxChipSelection(networkId = "whatsapp"), rooms)).isEqualTo(identifiers)
        assertThat(InboxFilters.roomListFilter(InboxChipSelection(unread = true, networkId = "whatsapp"), rooms))
            .isEqualTo(RoomListFilter.all(RoomListFilter.Unread, identifiers))
        // A network with no room yet matches nothing (the filter-empty line shows).
        assertThat(InboxFilters.roomListFilter(InboxChipSelection(networkId = "whatsapp"), emptySet()))
            .isEqualTo(RoomListFilter.Identifiers(emptyList()))
    }

    @Test
    fun `the row range leaves out the pinned chips`() {
        // At the top: chips and rows 0 to 7.
        assertThat(InboxListIndexes.rowRange((0..8).toList(), rowCount = 50)).isEqualTo(0..7)
        // Scrolled: the pinned chips stay in the visible items next to rows 10 to 17.
        assertThat(InboxListIndexes.rowRange(listOf(0) + (11..18).toList(), rowCount = 50)).isEqualTo(10..17)
        // Only the chips.
        assertThat(InboxListIndexes.rowRange(listOf(0), rowCount = 50).isEmpty()).isTrue()
        assertThat(InboxListIndexes.rowRange(emptyList(), rowCount = 50).isEmpty()).isTrue()
        // M8's longer header.
        assertThat(InboxListIndexes.rowRange((0..6).toList(), rowCount = 50, headerItemCount = 3)).isEqualTo(0..3)
    }

    @Test
    fun `the row range leaves out the filter-empty line`() {
        // No rows: the chips at 0 and the filter-empty line at 1.
        assertThat(InboxListIndexes.rowRange(listOf(0, 1), rowCount = 0).isEmpty()).isTrue()
        // Fewer rows than the screen holds: nothing past the last row.
        assertThat(InboxListIndexes.rowRange((0..8).toList(), rowCount = 3)).isEqualTo(0..2)
    }
}
