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
    fun `M8a - the main list is joined chats narrowed by the chips, and favourites are joined favourites`() {
        val rooms = setOf(room1)
        val identifiers = RoomListFilter.Identifiers(listOf(room1))
        assertThat(InboxFilters.mainListFilter(InboxChipSelection(), rooms)).isEqualTo(RoomListFilter.all(RoomListFilter.Joined))
        assertThat(InboxFilters.mainListFilter(InboxChipSelection(unread = true), rooms))
            .isEqualTo(RoomListFilter.all(RoomListFilter.Joined, RoomListFilter.Unread))
        assertThat(InboxFilters.mainListFilter(InboxChipSelection(unread = true, networkId = "whatsapp"), rooms))
            .isEqualTo(RoomListFilter.all(RoomListFilter.Joined, RoomListFilter.Unread, identifiers))
        assertThat(InboxFilters.favouritesFilter(InboxChipSelection(), rooms))
            .isEqualTo(RoomListFilter.all(RoomListFilter.Joined, RoomListFilter.Favorite))
        assertThat(InboxFilters.favouritesFilter(InboxChipSelection(networkId = "whatsapp"), rooms))
            .isEqualTo(RoomListFilter.all(RoomListFilter.Joined, RoomListFilter.Favorite, identifiers))
        assertThat(InboxFilters.favouritesFilter(InboxChipSelection(unread = true), rooms))
            .isEqualTo(RoomListFilter.all(RoomListFilter.Joined, RoomListFilter.Favorite, RoomListFilter.Unread))
    }

    @Test
    fun `M8a - the header items are the ones present, in order, and the chips are always last`() {
        assertThat(InboxHeader.items(hasBanner = false, hasRequests = false, hasFavourites = false))
            .containsExactly(InboxHeaderItem.CHIPS)
        assertThat(InboxHeader.items(hasBanner = true, hasRequests = true, hasFavourites = true))
            .containsExactly(InboxHeaderItem.BANNER, InboxHeaderItem.REQUESTS, InboxHeaderItem.FAVOURITES, InboxHeaderItem.CHIPS)
            .inOrder()
        assertThat(InboxHeader.items(hasBanner = false, hasRequests = true, hasFavourites = false))
            .containsExactly(InboxHeaderItem.REQUESTS, InboxHeaderItem.CHIPS)
            .inOrder()
        assertThat(InboxHeader.items(hasBanner = true, hasRequests = false, hasFavourites = true))
            .containsExactly(InboxHeaderItem.BANNER, InboxHeaderItem.FAVOURITES, InboxHeaderItem.CHIPS)
            .inOrder()
    }

    @Test
    fun `the row range leaves out the pinned chips`() {
        // At the top: chips and rows 0 to 7.
        assertThat(InboxListIndexes.rowRange((0..8).toList(), rowCount = 50, headerItemCount = 1)).isEqualTo(0..7)
        // Scrolled: the pinned chips stay in the visible items next to rows 10 to 17.
        assertThat(InboxListIndexes.rowRange(listOf(0) + (11..18).toList(), rowCount = 50, headerItemCount = 1)).isEqualTo(10..17)
        // Only the chips.
        assertThat(InboxListIndexes.rowRange(listOf(0), rowCount = 50, headerItemCount = 1).isEmpty()).isTrue()
        assertThat(InboxListIndexes.rowRange(emptyList(), rowCount = 50, headerItemCount = 1).isEmpty()).isTrue()
    }

    @Test
    fun `M8a - the row range follows the header items present`() {
        // Banner, Requests, grid and chips at 0 to 3: rows start at item 4.
        assertThat(InboxListIndexes.rowRange((0..6).toList(), rowCount = 50, headerItemCount = 4)).isEqualTo(0..2)
        // Scrolled past the grid: the chips (item 3) are pinned next to rows 5 to 12 (items 9 to 16).
        assertThat(InboxListIndexes.rowRange(listOf(3) + (9..16).toList(), rowCount = 50, headerItemCount = 4)).isEqualTo(5..12)
        // The grid goes (a chip filters every favourite out): the same visible items are now rows one further on.
        assertThat(InboxListIndexes.rowRange((0..6).toList(), rowCount = 50, headerItemCount = 3)).isEqualTo(0..3)
        // Only header items on screen: no row.
        assertThat(InboxListIndexes.rowRange((0..3).toList(), rowCount = 50, headerItemCount = 4).isEmpty()).isTrue()
    }

    @Test
    fun `the row range leaves out the filter-empty line`() {
        // No rows: the chips at 0 and the filter-empty line at 1.
        assertThat(InboxListIndexes.rowRange(listOf(0, 1), rowCount = 0, headerItemCount = 1).isEmpty()).isTrue()
        // Fewer rows than the screen holds: nothing past the last row.
        assertThat(InboxListIndexes.rowRange((0..8).toList(), rowCount = 3, headerItemCount = 1)).isEqualTo(0..2)
        // M8a: the same with the whole header.
        assertThat(InboxListIndexes.rowRange((0..8).toList(), rowCount = 3, headerItemCount = 4)).isEqualTo(0..2)
    }
}
