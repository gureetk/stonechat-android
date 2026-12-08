/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.search

import ca.gureet.stonechat.features.inbox.impl.datasource.InboxRowFactory
import ca.gureet.stonechat.features.inbox.impl.datasource.InboxSmallList
import ca.gureet.stonechat.features.inbox.impl.model.InboxRow
import ca.gureet.stonechat.features.inbox.impl.model.InboxRowKind
import ca.gureet.stonechat.features.networks.api.BridgeRegistry
import ca.gureet.stonechat.features.networks.api.RoomOrigins
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.matrix.api.roomlist.RoomListFilter
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow

/** Element's `RoomListSearchDataSource` page size. */
internal const val SEARCH_PAGE_SIZE = 30

/** The search shows at most this many chats: three pages. A name search that matches more needs more letters. */
internal const val SEARCH_MAX_ROWS = 90

/**
 * M8b: the search's own room list, in the style of Element's `RoomListSearchDataSource`: joined chats whose name matches
 * the query (`NormalizedMatchRoomName`, case and accents ignored), mapped by the same factory and hide rules as the inbox.
 * Invites are never results (they are in Requests). It lives in [coroutineScope], which the search presenter ends when
 * the search closes, so the list only runs while the search is open.
 */
internal class InboxSearchDataSource(
    roomListService: RoomListService,
    rowFactory: InboxRowFactory,
    dispatchers: CoroutineDispatchers,
    coroutineScope: CoroutineScope,
    roomOrigins: RoomOrigins,
    bridgeRegistry: BridgeRegistry,
) {
    private val list = InboxSmallList(
        roomListService = roomListService,
        pageSize = SEARCH_PAGE_SIZE,
        maxRows = SEARCH_MAX_ROWS,
        pageAll = true,
        keep = { it.kind == InboxRowKind.CHAT },
        rowFactory = rowFactory,
        dispatchers = dispatchers,
        sessionCoroutineScope = coroutineScope,
        roomOrigins = roomOrigins,
        bridgeRegistry = bridgeRegistry,
    )

    /** The matching chats, in the SDK's order. Replays the latest list. */
    val rows: Flow<ImmutableList<InboxRow>> = list.rows

    /** Starts with a filter that matches nothing, until there is a query. */
    fun launchIn(coroutineScope: CoroutineScope): Job = list.launchIn(coroutineScope, initialFilter = RoomListFilter.None)

    suspend fun setQuery(query: String) {
        list.updateFilter(filterFor(query))
    }

    companion object {
        /** A blank query matches nothing (the overlay shows its hint instead); any other is joined chats by name. */
        fun filterFor(query: String): RoomListFilter = if (query.isBlank()) {
            RoomListFilter.None
        } else {
            RoomListFilter.all(RoomListFilter.Joined, RoomListFilter.NormalizedMatchRoomName(query.trim()))
        }
    }
}
