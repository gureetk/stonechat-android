/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.datasource

import ca.gureet.stonechat.features.inbox.impl.model.InboxRow
import ca.gureet.stonechat.features.networks.api.BridgeRegistry
import ca.gureet.stonechat.features.networks.api.RoomOrigins
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.matrix.api.roomlist.DynamicRoomList
import io.element.android.libraries.matrix.api.roomlist.RoomList
import io.element.android.libraries.matrix.api.roomlist.RoomListFilter
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

/**
 * M8a: a small room list of its own beside the main one (the favourites grid, the Requests screen). Its rows are built
 * by the same [InboxRowFactory] and pass the same [InboxHideRules] (hidden bridge rooms, badges) as the main list's.
 *
 * Rows are built again on every change: these lists hold a few rows, so the main list's row cache is not worth copying.
 * [keep] checks each row again on the device, because the SDK can send a first page before the list's filter is set
 * (the filter is applied when the list's controller is created, see `RustDynamicRoomList.onControllerCreated`).
 *
 * @param pageAll load page after page until the list stops filling them, up to [maxRows] (the Requests screen shows every
 *   invite and its row shows their count). Off for a list that shows its first page only.
 */
internal class InboxSmallList(
    roomListService: RoomListService,
    private val pageSize: Int,
    private val maxRows: Int,
    private val pageAll: Boolean,
    private val keep: (InboxRow) -> Boolean,
    private val rowFactory: InboxRowFactory,
    private val dispatchers: CoroutineDispatchers,
    sessionCoroutineScope: CoroutineScope,
    private val roomOrigins: RoomOrigins,
    private val bridgeRegistry: BridgeRegistry,
) {
    private val roomList: DynamicRoomList = roomListService.createRoomList(
        pageSize = pageSize,
        source = RoomList.Source.All,
        coroutineScope = sessionCoroutineScope,
    )
    private val rowsFlow = MutableSharedFlow<ImmutableList<InboxRow>>(replay = 1)

    /** The rows to show, in the SDK's order (most recent activity first). Replays the latest list. */
    val rows: Flow<ImmutableList<InboxRow>> = rowsFlow

    /** Builds the rows while [coroutineScope] is active, after setting [initialFilter] when there is one. */
    fun launchIn(coroutineScope: CoroutineScope, initialFilter: RoomListFilter?): Job = coroutineScope.launch {
        initialFilter?.let { roomList.updateFilter(it) }
        val built = roomList.summaries
            .onEach { summaries -> if (pageAll) loadMoreIfFull(summaries) }
            .map { summaries -> summaries.distinctBy { it.roomId }.map(rowFactory::create) }
            .flowOn(dispatchers.computation)
        combine(built, roomOrigins.badges, bridgeRegistry.hiddenRoomIds, bridgeRegistry.botUserIds) { rows, badges, hidden, bots ->
            InboxHideRules.apply(rows, badges, hidden, bots).filter(keep).take(maxRows).toImmutableList()
        }
            .flowOn(dispatchers.computation)
            .collect { rowsFlow.emit(it) }
    }

    suspend fun updateFilter(filter: RoomListFilter) {
        roomList.updateFilter(filter)
    }

    // A list that filled whole pages may have more: ask for the next. A partly filled page is the end.
    private suspend fun loadMoreIfFull(summaries: List<RoomSummary>) {
        if (summaries.isNotEmpty() && summaries.size % pageSize == 0 && summaries.size < maxRows) {
            roomList.loadMore()
        }
    }
}
