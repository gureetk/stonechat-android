/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.datasource

import ca.gureet.stonechat.features.inbox.impl.model.InboxRow
import ca.gureet.stonechat.features.inbox.impl.model.InboxRowKind
import ca.gureet.stonechat.features.networks.api.BridgeRegistry
import ca.gureet.stonechat.features.networks.api.RoomOrigins
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.roomlist.RoomListFilter
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow

/** The grid holds two rows of four (brief decision 6). */
internal const val FAVOURITES_MAX = 8

/**
 * M8a: the favourites grid's list: joined favourites in the SDK's order (most recent activity first), one page of
 * [FAVOURITES_MAX], never paged. Its filter is set by the inbox presenter from the chips
 * ([ca.gureet.stonechat.features.inbox.impl.model.InboxFilters.favouritesFilter]), so the grid follows them.
 */
@Inject
@SingleIn(SessionScope::class)
class InboxFavouritesDataSource(
    roomListService: RoomListService,
    rowFactory: InboxRowFactory,
    dispatchers: CoroutineDispatchers,
    @SessionCoroutineScope sessionCoroutineScope: CoroutineScope,
    roomOrigins: RoomOrigins,
    bridgeRegistry: BridgeRegistry,
) {
    private val list = InboxSmallList(
        roomListService = roomListService,
        pageSize = FAVOURITES_MAX,
        maxRows = FAVOURITES_MAX,
        pageAll = false,
        keep = { it.kind == InboxRowKind.CHAT && it.isFavorite },
        rowFactory = rowFactory,
        dispatchers = dispatchers,
        sessionCoroutineScope = sessionCoroutineScope,
        roomOrigins = roomOrigins,
        bridgeRegistry = bridgeRegistry,
    )

    /** At most [FAVOURITES_MAX] favourites. Replays the latest list. */
    val rows: Flow<ImmutableList<InboxRow>> = list.rows

    fun launchIn(coroutineScope: CoroutineScope): Job = list.launchIn(coroutineScope, initialFilter = null)

    suspend fun updateFilter(filter: RoomListFilter) {
        list.updateFilter(filter)
    }
}
