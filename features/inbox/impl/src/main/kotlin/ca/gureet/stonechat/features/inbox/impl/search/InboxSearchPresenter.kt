/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.search

import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import ca.gureet.stonechat.features.inbox.impl.datasource.InboxRowFactory
import ca.gureet.stonechat.features.inbox.impl.model.InboxRow
import ca.gureet.stonechat.features.networks.api.BridgeRegistry
import ca.gureet.stonechat.features.networks.api.RoomOrigins
import dev.zacsweers.metro.Inject
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.delay

/** Typing is applied to the room list after this pause (brief M8, Part 5). */
internal const val SEARCH_DEBOUNCE_MS = 200L

/** Results whose network is asked for, nearest first. Cheap for rooms already known. */
private const val SEARCH_RESOLVE_COUNT = 30

/**
 * M8b: the search overlay's state, after Element's `RoomListSearchPresenter`. Its room list ([InboxSearchDataSource]) is
 * created when the search opens and ends when it closes. A blank query shows a hint; a query is applied after
 * [SEARCH_DEBOUNCE_MS] of no typing. Closing clears the query, and the search is not kept across a restart (Element does
 * the same: it is not saveable).
 */
@Inject
class InboxSearchPresenter(
    private val roomListService: RoomListService,
    private val rowFactory: InboxRowFactory,
    private val dispatchers: CoroutineDispatchers,
    private val roomOrigins: RoomOrigins,
    private val bridgeRegistry: BridgeRegistry,
) : Presenter<InboxSearchState> {
    @Composable
    override fun present(): InboxSearchState {
        var isActive by remember { mutableStateOf(false) }
        val queryState = rememberTextFieldState()
        val query = queryState.text.toString()

        val results = if (isActive) activeResults(query) else InboxSearchResults.Blank

        fun handleEvent(event: InboxSearchEvent) {
            when (event) {
                InboxSearchEvent.Open -> {
                    queryState.clearText()
                    isActive = true
                }
                InboxSearchEvent.Close -> {
                    // The query first: a state between the two writes is then an open search with an empty query, never a closed one holding a query.
                    queryState.clearText()
                    isActive = false
                }
                InboxSearchEvent.ClearQuery -> queryState.clearText()
            }
        }

        return InboxSearchState(
            isActive = isActive,
            queryState = queryState,
            query = query,
            results = results,
            eventSink = ::handleEvent,
        )
    }

    /** Composed only while the search is open: leaving the composition ends the list's scope. */
    @Composable
    private fun activeResults(query: String): InboxSearchResults {
        val coroutineScope = rememberCoroutineScope()
        val dataSource = remember {
            InboxSearchDataSource(
                roomListService = roomListService,
                rowFactory = rowFactory,
                dispatchers = dispatchers,
                coroutineScope = coroutineScope,
                roomOrigins = roomOrigins,
                bridgeRegistry = bridgeRegistry,
            )
        }
        LaunchedEffect(dataSource) {
            dataSource.launchIn(this)
        }
        // The query the list's filter holds now, and the rows that arrived for it. Rows are only shown for an applied query.
        var appliedQuery by remember { mutableStateOf("") }
        LaunchedEffect(query) {
            if (query.isNotBlank()) {
                delay(SEARCH_DEBOUNCE_MS)
            }
            dataSource.setQuery(query)
            appliedQuery = query
        }
        val rows by produceState<ImmutableList<InboxRow>?>(initialValue = null, dataSource) {
            dataSource.rows.collect { value = it }
        }
        // Ask which network the first results belong to, as the inbox does for its visible rows.
        LaunchedEffect(rows) {
            rows?.take(SEARCH_RESOLVE_COUNT)?.map { it.roomId }?.takeIf { it.isNotEmpty() }?.let { roomOrigins.resolve(it) }
        }
        val current = rows
        return when {
            query.isBlank() -> InboxSearchResults.Blank
            appliedQuery.isBlank() || current == null -> InboxSearchResults.Loading
            else -> InboxSearchResults.Rows(current)
        }
    }
}
