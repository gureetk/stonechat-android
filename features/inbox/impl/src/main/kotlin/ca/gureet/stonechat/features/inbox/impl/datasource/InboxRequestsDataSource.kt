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

internal const val REQUESTS_PAGE_SIZE = 20

/** Invites past this many are not listed (nor counted). A real account has a handful. */
internal const val REQUESTS_MAX_ROWS = 200

/**
 * M8a: the invites, for the Requests row (their count) and the Requests screen. Its own room list with
 * [RoomListFilter.Invite], which keeps space invites too (the SDK's base filter lets space invites through, M5). Invites
 * hidden by M7's rule (a bridge bot's invite to a room with only the bot) are neither listed nor counted.
 *
 * Launched by the inbox presenter, which lives as long as the inbox flow, so the Requests screen reads the same rows.
 */
@Inject
@SingleIn(SessionScope::class)
class InboxRequestsDataSource(
    roomListService: RoomListService,
    rowFactory: InboxRowFactory,
    dispatchers: CoroutineDispatchers,
    @SessionCoroutineScope sessionCoroutineScope: CoroutineScope,
    roomOrigins: RoomOrigins,
    bridgeRegistry: BridgeRegistry,
) {
    private val list = InboxSmallList(
        roomListService = roomListService,
        pageSize = REQUESTS_PAGE_SIZE,
        maxRows = REQUESTS_MAX_ROWS,
        pageAll = true,
        keep = { it.kind == InboxRowKind.INVITE },
        rowFactory = rowFactory,
        dispatchers = dispatchers,
        sessionCoroutineScope = sessionCoroutineScope,
        roomOrigins = roomOrigins,
        bridgeRegistry = bridgeRegistry,
    )

    /** The invites, most recent first. Replays the latest list. */
    val rows: Flow<ImmutableList<InboxRow>> = list.rows

    fun launchIn(coroutineScope: CoroutineScope): Job = list.launchIn(coroutineScope, initialFilter = RoomListFilter.Invite)
}
