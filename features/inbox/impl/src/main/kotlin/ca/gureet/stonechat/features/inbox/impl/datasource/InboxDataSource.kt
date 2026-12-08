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
import io.element.android.libraries.androidutils.system.DateTimeObserver
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.notificationsettings.NotificationSettingsService
import io.element.android.libraries.matrix.api.roomlist.RoomList
import io.element.android.libraries.matrix.api.roomlist.RoomListFilter
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.matrix.api.roomlist.updateVisibleRange
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds

// The same paging values as Element's RoomListDataSource (features/home/impl).
internal const val INBOX_PAGE_SIZE = 20
private const val PAGINATION_THRESHOLD = 3 * INBOX_PAGE_SIZE
private const val EXTENDED_VISIBLE_RANGE_SIZE = 40
private val SUBSCRIBE_TO_VISIBLE_ROOMS_DEBOUNCE = 300.milliseconds
private val NOTIFICATION_SETTINGS_DEBOUNCE = 500.milliseconds

/** M7: rooms after the visible range whose origin is asked for, besides the visible ones (the brief's "next 20"). */
internal const val RESOLVE_LOOKAHEAD = 20

/**
 * The inbox's one paged room list. A small copy of the paging logic of Element's `RoomListDataSource`, which lives in
 * an impl module the inbox cannot depend on.
 *
 * - One [io.element.android.libraries.matrix.api.roomlist.DynamicRoomList] (page size 20, all rooms). M8a: joined chats
 *   only, narrowed by the chips (InboxFilters.mainListFilter, set by the presenter from the start).
 * - Rows are built off the main thread. A row whose [RoomSummary] is unchanged since the last emission is reused, so a
 *   new message rebuilds one row, not the page.
 * - Rows are rebuilt when notification settings change and when the date or time zone changes (the time texts).
 */
@Inject
@SingleIn(SessionScope::class)
class InboxDataSource(
    private val roomListService: RoomListService,
    private val rowFactory: InboxRowFactory,
    private val dispatchers: CoroutineDispatchers,
    private val notificationSettingsService: NotificationSettingsService,
    @SessionCoroutineScope private val sessionCoroutineScope: CoroutineScope,
    private val dateTimeObserver: DateTimeObserver,
    private val roomOrigins: RoomOrigins,
    private val bridgeRegistry: BridgeRegistry,
) {
    private val roomList = roomListService.createRoomList(
        pageSize = INBOX_PAGE_SIZE,
        source = RoomList.Source.All,
        coroutineScope = sessionCoroutineScope,
    )
    // M7: rows as the cache builds them, before the hide rules and the badges. Rebuilt only when summaries change.
    private val cachedRowsFlow = MutableSharedFlow<ImmutableList<InboxRow>>(replay = 1)

    // The rows the screen shows: hidden rows dropped, badges set (the second step, InboxHideRules.apply).
    private val rowsFlow = MutableSharedFlow<ImmutableList<InboxRow>>(replay = 1)
    private val lock = Mutex()

    // Rows of the last emission, by the summary they were built from. Guarded by [lock].
    private var rowCache: Map<RoomSummary, InboxRow> = emptyMap()
    private var subscribeJob: Job? = null

    /** The rows, newest first, in the SDK's order. Replays the latest list. */
    val rows: Flow<ImmutableList<InboxRow>> = rowsFlow

    val loadingState: StateFlow<RoomList.LoadingState> = roomList.loadingState

    init {
        observeNotificationSettings()
        observeDateTimeChanges()
    }

    /**
     * Maps the SDK's summaries to rows while [coroutineScope] is active. M7: a second step after the row cache drops the
     * hidden rows and sets the badges, again whenever the badges, the hidden rooms or the bots change. That step never
     * rebuilds the cached rows.
     */
    fun launchIn(coroutineScope: CoroutineScope): Job = coroutineScope.launch {
        roomList.summaries
            .onEach { summaries -> emitRows(summaries, reuseRows = true) }
            .launchIn(this)
        combine(cachedRowsFlow, roomOrigins.badges, bridgeRegistry.hiddenRoomIds, bridgeRegistry.botUserIds) { rows, badges, hidden, bots ->
            // M8a: joined chats only. The filter (InboxFilters.mainListFilter) does this; the check covers a first page
            // that arrives before the filter is set. Invites are on the Requests screen.
            InboxHideRules.apply(rows.filter { it.kind == InboxRowKind.CHAT }, badges, hidden, bots)
        }
            .flowOn(dispatchers.computation)
            .onEach { rowsFlow.emit(it) }
            .launchIn(this)
    }

    /** M7: the filter of the chips. M8a: always InboxFilters.mainListFilter, which keeps joined chats only. */
    suspend fun updateFilter(filter: RoomListFilter) {
        roomList.updateFilter(filter)
    }

    /** Pages in more rooms near the end of the list and keeps the visible rooms (and the next ones) up to date. */
    suspend fun updateVisibleRange(range: IntRange) = coroutineScope {
        launch {
            roomList.updateVisibleRange(range, PAGINATION_THRESHOLD)
        }
        subscribeJob?.cancel()
        subscribeJob = launch {
            delay(SUBSCRIBE_TO_VISIBLE_ROOMS_DEBOUNCE)
            if (range.isEmpty()) return@launch
            val rows = rowsFlow.first()
            val extendedRange = range.first until range.last + EXTENDED_VISIBLE_RANGE_SIZE / 2
            val roomIds = extendedRange.mapNotNull { index -> rows.getOrNull(index)?.roomId }
            roomListService.subscribeToVisibleRooms(roomIds)
            // M7: ask which network the shown rooms and the next ones belong to, nearest first. Cheap for known rooms.
            roomOrigins.resolve(
                (range.first..range.last + RESOLVE_LOOKAHEAD).mapNotNull { index -> rows.getOrNull(index)?.roomId }
            )
        }
    }

    @OptIn(FlowPreview::class)
    private fun observeNotificationSettings() {
        notificationSettingsService.notificationSettingsChangeFlow
            .debounce(NOTIFICATION_SETTINGS_DEBOUNCE)
            .onEach { roomList.rebuildSummaries() }
            .launchIn(sessionCoroutineScope)
    }

    private fun observeDateTimeChanges() {
        dateTimeObserver.changes
            .onEach {
                // Today's times become yesterday's dates: build every row again.
                roomList.summaries.replayCache.firstOrNull()?.let { emitRows(it, reuseRows = false) }
            }
            .launchIn(sessionCoroutineScope)
    }

    private suspend fun emitRows(summaries: List<RoomSummary>, reuseRows: Boolean) = withContext(dispatchers.computation) {
        lock.withLock {
            val previous = if (reuseRows) rowCache else emptyMap()
            val next = HashMap<RoomSummary, InboxRow>(summaries.size)
            // Element saw the SDK list a room twice (element-x-android#5031); keep the first, as Element does.
            val rows = summaries.distinctBy { it.roomId }.map { summary ->
                val row = previous[summary] ?: rowFactory.create(summary)
                next[summary] = row
                row
            }
            rowCache = next
            cachedRowsFlow.emit(rows.toImmutableList())
        }
    }
}
