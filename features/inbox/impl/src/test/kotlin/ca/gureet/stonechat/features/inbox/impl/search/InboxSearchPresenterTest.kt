/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.search

import ca.gureet.stonechat.features.inbox.impl.datasource.InboxRowFactory
import ca.gureet.stonechat.features.networks.api.NetworkBadge
import ca.gureet.stonechat.features.networks.test.FakeBridgeRegistry
import ca.gureet.stonechat.features.networks.test.FakeRoomOrigins
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.dateformatter.test.FakeDateFormatter
import io.element.android.libraries.eventformatter.test.FakeRoomLatestEventFormatter
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.roomlist.RoomListFilter
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.test.room.aRoomMember
import io.element.android.libraries.matrix.test.room.aRoomSummary
import io.element.android.libraries.matrix.test.roomlist.FakeDynamicRoomList
import io.element.android.libraries.matrix.test.roomlist.FakeRoomListService
import io.element.android.tests.testutils.WarmUpRule
import io.element.android.tests.testutils.consumeItemsUntilPredicate
import io.element.android.tests.testutils.test
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

/** M8b: the search overlay's presenter and its room list. */
@OptIn(ExperimentalCoroutinesApi::class)
class InboxSearchPresenterTest {
    @get:Rule
    val warmUpRule = WarmUpRule()

    private val bot = UserId("@whatsappbot:example.org")

    private fun roomId(n: Int) = RoomId("!room$n:example.org")

    @Test
    fun `the filter for a query is joined chats by name, and a blank query matches nothing`() {
        assertThat(InboxSearchDataSource.filterFor("book"))
            .isEqualTo(RoomListFilter.all(RoomListFilter.Joined, RoomListFilter.NormalizedMatchRoomName("book")))
        assertThat(InboxSearchDataSource.filterFor("  club "))
            .isEqualTo(RoomListFilter.all(RoomListFilter.Joined, RoomListFilter.NormalizedMatchRoomName("club")))
        assertThat(InboxSearchDataSource.filterFor("")).isEqualTo(RoomListFilter.None)
        assertThat(InboxSearchDataSource.filterFor("   ")).isEqualTo(RoomListFilter.None)
    }

    @Test
    fun `closed, the search runs no room list, opened it shows the hint and its own list of 30 matches nothing`() = runTest {
        var created = 0
        var pageSize = 0
        val roomList = FakeDynamicRoomList()
        // The fake service builds its allRooms list (page size Int.MAX_VALUE) when constructed: only the others are counted.
        val roomListService = FakeRoomListService(
            createRoomListLambda = { size ->
                if (size != Int.MAX_VALUE) {
                    created++
                    pageSize = size
                }
                roomList
            },
        )
        val presenter = createPresenter(roomListService)
        presenter.test {
            val closed = awaitItem()
            assertThat(closed.isActive).isFalse()
            assertThat(closed.results).isEqualTo(InboxSearchResults.Blank)
            runCurrent()
            assertThat(created).isEqualTo(0)
            closed.eventSink(InboxSearchEvent.Open)
            val open = consumeItemsUntilPredicate { it.isActive }.last()
            assertThat(open.results).isEqualTo(InboxSearchResults.Blank)
            runCurrent()
            assertThat(created).isEqualTo(1)
            assertThat(pageSize).isEqualTo(SEARCH_PAGE_SIZE)
            assertThat(roomList.currentFilter.value).isEqualTo(RoomListFilter.None)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `typing is applied after 200 ms of no typing`() = runTest {
        val filters = mutableListOf<RoomListFilter>()
        val roomList = FakeDynamicRoomList(updateFilterLambda = { filters += it })
        createPresenter(FakeRoomListService(createRoomListLambda = { roomList })).test {
            awaitItem().eventSink(InboxSearchEvent.Open)
            val state = consumeItemsUntilPredicate { it.isActive }.last()
            runCurrent()
            filters.clear()
            // Events only, no waiting for states in between: waiting could let the test's clock run ahead.
            state.queryState.edit { replace(0, length, "b") }
            runCurrent()
            advanceTimeBy(100.milliseconds)
            state.queryState.edit { replace(0, length, "bo") }
            runCurrent()
            advanceTimeBy(150.milliseconds)
            // 250 ms after "b" but only 150 after "bo": nothing applied yet, and no results are shown for it.
            assertThat(filters).isEmpty()
            assertThat(expectMostRecentItem().results).isEqualTo(InboxSearchResults.Loading)
            advanceTimeBy(100.milliseconds)
            assertThat(filters).containsExactly(InboxSearchDataSource.filterFor("bo"))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `results are joined chats with their badges, without hidden bridge rooms or invites`() = runTest {
        val summaries = MutableStateFlow<List<RoomSummary>>(emptyList())
        val roomList = FakeDynamicRoomList(summaries = summaries)
        val origins = FakeRoomOrigins(badges = mapOf(roomId(1) to WHATSAPP))
        val registry = FakeBridgeRegistry(botUserIds = setOf(bot), hiddenRoomIds = setOf(roomId(4)))
        createPresenter(FakeRoomListService(createRoomListLambda = { roomList }), roomOrigins = origins, bridgeRegistry = registry).test {
            awaitItem().eventSink(InboxSearchEvent.Open)
            consumeItemsUntilPredicate { it.isActive }.last().queryState.edit { replace(0, length, "club") }
            advanceTimeBy(300.milliseconds)
            summaries.value = listOf(
                aRoomSummary(roomId = roomId(1), name = "Book club"),
                // The bot's direct room, an invite (a first page can come before the filter) and a management room.
                aRoomSummary(roomId = roomId(2), name = "club bot", isDirect = true, heroes = listOf(MatrixUser(bot))),
                aRoomSummary(roomId = roomId(3), name = "Club invite", currentUserMembership = CurrentUserMembership.INVITED, inviter = aRoomMember()),
                aRoomSummary(roomId = roomId(4), name = "club management"),
                aRoomSummary(roomId = roomId(5), name = "Climbing club"),
            )
            val state = consumeItemsUntilPredicate { (it.results as? InboxSearchResults.Rows)?.rows?.isNotEmpty() == true }.last()
            val rows = (state.results as InboxSearchResults.Rows).rows
            assertThat(rows.map { it.roomId }).containsExactly(roomId(1), roomId(5)).inOrder()
            assertThat(rows.first().network?.name).isEqualTo("WhatsApp")
            // Their networks are asked for, as the inbox does for its visible rows.
            runCurrent()
            assertThat(origins.resolveCalls.last()).containsExactly(roomId(1), roomId(5)).inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a query with no match is an empty result, the clear button and closing clear the query`() = runTest {
        val summaries = MutableStateFlow<List<RoomSummary>>(emptyList())
        val roomList = FakeDynamicRoomList(summaries = summaries)
        createPresenter(FakeRoomListService(createRoomListLambda = { roomList })).test {
            awaitItem().eventSink(InboxSearchEvent.Open)
            consumeItemsUntilPredicate { it.isActive }.last().queryState.edit { replace(0, length, "zzz") }
            advanceTimeBy(300.milliseconds)
            var state = consumeItemsUntilPredicate { it.results == InboxSearchResults.Rows(persistentListOf()) }.last()
            // The clear button empties the field and keeps the search open.
            state.eventSink(InboxSearchEvent.ClearQuery)
            state = consumeItemsUntilPredicate { it.query.isEmpty() }.last()
            assertThat(state.isActive).isTrue()
            assertThat(state.queryState.text.toString()).isEmpty()
            assertThat(state.results).isEqualTo(InboxSearchResults.Blank)
            state.queryState.edit { replace(0, length, "zzz") }
            state = consumeItemsUntilPredicate { it.query == "zzz" }.last()
            state.eventSink(InboxSearchEvent.Close)
            state = consumeItemsUntilPredicate { !it.isActive }.last()
            assertThat(state.query).isEmpty()
            assertThat(state.results).isEqualTo(InboxSearchResults.Blank)
            // Opened again, the query starts empty.
            state.eventSink(InboxSearchEvent.Open)
            state = consumeItemsUntilPredicate { it.isActive }.last()
            assertThat(state.query).isEmpty()
            assertThat(state.results).isEqualTo(InboxSearchResults.Blank)
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun TestScope.createPresenter(
        roomListService: FakeRoomListService,
        roomOrigins: FakeRoomOrigins = FakeRoomOrigins(),
        bridgeRegistry: FakeBridgeRegistry = FakeBridgeRegistry(),
    ) = InboxSearchPresenter(
        roomListService = roomListService,
        rowFactory = InboxRowFactory(dateFormatter = FakeDateFormatter(), roomLatestEventFormatter = FakeRoomLatestEventFormatter()),
        dispatchers = testCoroutineDispatchers(),
        roomOrigins = roomOrigins,
        bridgeRegistry = bridgeRegistry,
    )
}

private val WHATSAPP = NetworkBadge(networkId = "whatsapp", name = "WhatsApp", iconMxcUrl = null)
