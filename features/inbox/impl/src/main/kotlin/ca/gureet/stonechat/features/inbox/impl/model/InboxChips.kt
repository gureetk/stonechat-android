/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.model

import androidx.compose.runtime.Immutable
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.roomlist.RoomListFilter
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** M7: which chips are on. Unread and one network can be on together. Nothing on is the All chip. */
@Immutable
data class InboxChipSelection(
    val unread: Boolean = false,
    val networkId: String? = null,
) {
    val isAll: Boolean get() = !unread && networkId == null
}

/** M7: the chip row: All, Unread, then one chip per network (its name, never an icon). */
@Immutable
data class InboxChips(
    val networks: ImmutableList<InboxChip> = persistentListOf(),
    val selection: InboxChipSelection = InboxChipSelection(),
)

@Immutable
data class InboxChip(
    val networkId: String,
    val name: String,
)

/**
 * M7: the one filter the chips make. M8's favourites and search apply the same function, so the chips narrow every
 * list the same way. A network chip filters on the rooms [RoomOrigins.roomsOf][ca.gureet.stonechat.features.networks.api.RoomOrigins.roomsOf]
 * gives for it; an empty set matches no room. The SDK's [RoomListFilter.Unread] is "an unread count in one category, or
 * marked unread", which differs from the row's own highlight rule (InboxUnreadRules) for a muted room with messages.
 */
object InboxFilters {
    fun roomListFilter(selection: InboxChipSelection, networkRooms: Set<RoomId>): RoomListFilter {
        val network = selection.networkId?.let { RoomListFilter.Identifiers(networkRooms.toList()) }
        return when {
            selection.unread && network != null -> RoomListFilter.all(RoomListFilter.Unread, network)
            selection.unread -> RoomListFilter.Unread
            network != null -> network
            else -> RoomListFilter.all()
        }
    }

    /**
     * M8a: the main list's filter: joined chats only (invites are on the Requests screen, and a knocked room leaves the
     * list), narrowed by the chips. The filter composition function for every list that follows the chips.
     */
    fun mainListFilter(selection: InboxChipSelection, networkRooms: Set<RoomId>): RoomListFilter =
        RoomListFilter.All(listOf(RoomListFilter.Joined) + parts(roomListFilter(selection, networkRooms)))

    /** M8a: the favourites grid's filter: joined favourites, narrowed by the chips (brief decision 5). */
    fun favouritesFilter(selection: InboxChipSelection, networkRooms: Set<RoomId>): RoomListFilter =
        RoomListFilter.All(listOf(RoomListFilter.Joined, RoomListFilter.Favorite) + parts(roomListFilter(selection, networkRooms)))

    // An All is flattened into the outer one, so "nothing selected" adds nothing.
    private fun parts(filter: RoomListFilter): List<RoomListFilter> = (filter as? RoomListFilter.All)?.filters ?: listOf(filter)
}
