/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.datasource

import app.cash.turbine.test
import ca.gureet.stonechat.features.inbox.impl.FakeDateTimeObserver
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.androidutils.system.DateTimeObserver
import io.element.android.libraries.dateformatter.test.FakeDateFormatter
import io.element.android.libraries.eventformatter.test.FakeRoomLatestEventFormatter
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.A_ROOM_ID_3
import io.element.android.libraries.matrix.test.notificationsettings.FakeNotificationSettingsService
import io.element.android.libraries.matrix.test.room.aRoomSummary
import io.element.android.libraries.matrix.test.roomlist.FakeDynamicRoomList
import io.element.android.libraries.matrix.test.roomlist.FakeRoomListService
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Instant
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class InboxDataSourceTest {
    private var formatCount = 0
    private var timeText = "Today"
    private val dateFormatter = FakeDateFormatter { _, _, _ ->
        formatCount++
        timeText
    }

    private fun TestScope.createDataSource(
        roomListService: RoomListService,
        dateTimeObserver: DateTimeObserver = FakeDateTimeObserver(),
    ) = InboxDataSource(
        roomListService = roomListService,
        rowFactory = InboxRowFactory(dateFormatter = dateFormatter, roomLatestEventFormatter = FakeRoomLatestEventFormatter()),
        dispatchers = testCoroutineDispatchers(),
        notificationSettingsService = FakeNotificationSettingsService(),
        sessionCoroutineScope = backgroundScope,
        dateTimeObserver = dateTimeObserver,
    )

    @Test
    fun `the list is created with a page size of 20`() = runTest {
        var pageSize = 0
        val roomListService = FakeRoomListService(createRoomListLambda = { size -> pageSize = size; FakeDynamicRoomList(pageSize = size) })
        createDataSource(roomListService)
        assertThat(pageSize).isEqualTo(20)
    }

    @Test
    fun `rows appear in the order of the room list`() = runTest {
        val roomList = FakeDynamicRoomList(
            summaries = MutableStateFlow(
                listOf(aRoomSummary(roomId = A_ROOM_ID_2), aRoomSummary(roomId = A_ROOM_ID), aRoomSummary(roomId = A_ROOM_ID_3))
            )
        )
        val dataSource = createDataSource(FakeRoomListService(createRoomListLambda = { roomList }))
        dataSource.rows.test {
            dataSource.launchIn(backgroundScope)
            assertThat(awaitItem().map { it.roomId }).containsExactly(A_ROOM_ID_2, A_ROOM_ID, A_ROOM_ID_3).inOrder()
        }
    }

    @Test
    fun `a change to one room rebuilds that row only`() = runTest {
        val summaries = MutableStateFlow(listOf(aRoomSummary(roomId = A_ROOM_ID), aRoomSummary(roomId = A_ROOM_ID_2)))
        val dataSource = createDataSource(FakeRoomListService(createRoomListLambda = { FakeDynamicRoomList(summaries = summaries) }))
        dataSource.rows.test {
            dataSource.launchIn(backgroundScope)
            val first = awaitItem()
            assertThat(formatCount).isEqualTo(2)

            // A new message in the second room moves it to the top.
            summaries.value = listOf(aRoomSummary(roomId = A_ROOM_ID_2, numUnreadMessages = 1), aRoomSummary(roomId = A_ROOM_ID))
            val second = awaitItem()
            assertThat(second.map { it.roomId }).containsExactly(A_ROOM_ID_2, A_ROOM_ID).inOrder()
            assertThat(second[0].unread.indicatorCount).isEqualTo(0L)
            assertThat(second[1]).isSameInstanceAs(first[0])
            assertThat(formatCount).isEqualTo(3)
        }
    }

    @Test
    fun `a room listed twice by the SDK shows once`() = runTest {
        val roomList = FakeDynamicRoomList(
            summaries = MutableStateFlow(listOf(aRoomSummary(roomId = A_ROOM_ID), aRoomSummary(roomId = A_ROOM_ID), aRoomSummary(roomId = A_ROOM_ID_2)))
        )
        val dataSource = createDataSource(FakeRoomListService(createRoomListLambda = { roomList }))
        dataSource.rows.test {
            dataSource.launchIn(backgroundScope)
            assertThat(awaitItem().map { it.roomId }).containsExactly(A_ROOM_ID, A_ROOM_ID_2).inOrder()
        }
    }

    @Test
    fun `a date change rebuilds every row`() = runTest {
        val roomList = FakeDynamicRoomList(summaries = MutableStateFlow(listOf(aRoomSummary(roomId = A_ROOM_ID))))
        val dateTimeObserver = FakeDateTimeObserver()
        val dataSource = createDataSource(FakeRoomListService(createRoomListLambda = { roomList }), dateTimeObserver)
        dataSource.rows.test {
            dataSource.launchIn(backgroundScope)
            assertThat(awaitItem().single().time).isEqualTo("Today")
            timeText = "Yesterday"
            dateTimeObserver.given(DateTimeObserver.Event.DateChanged(Instant.MIN, Instant.now()))
            assertThat(awaitItem().single().time).isEqualTo("Yesterday")
            timeText = "Mon"
            dateTimeObserver.given(DateTimeObserver.Event.TimeZoneChanged)
            assertThat(awaitItem().single().time).isEqualTo("Mon")
        }
    }

    @Test
    fun `scrolling near the end loads more, and the visible rooms are subscribed after a pause`() = runTest {
        val loadMore = lambdaRecorder<Unit> { }
        val subscribe = lambdaRecorder { _: List<RoomId> -> }
        val roomList = FakeDynamicRoomList(
            summaries = MutableStateFlow(listOf(aRoomSummary(roomId = A_ROOM_ID), aRoomSummary(roomId = A_ROOM_ID_2))),
            pageSize = 20,
            loadMoreLambda = { loadMore() },
        )
        val dataSource = createDataSource(FakeRoomListService(createRoomListLambda = { roomList }, subscribeToVisibleRoomsLambda = subscribe))
        dataSource.launchIn(backgroundScope)
        runCurrent()

        launch { dataSource.updateVisibleRange(0..1) }
        runCurrent()
        loadMore.assertions().isCalledOnce()
        subscribe.assertions().isNeverCalled()

        advanceTimeBy(1.seconds)
        subscribe.assertions().isCalledOnce().with(value(listOf(A_ROOM_ID, A_ROOM_ID_2)))
    }

    @Test
    fun `a second visible range soon after the first replaces its subscription`() = runTest {
        val subscribe = lambdaRecorder { _: List<RoomId> -> }
        val roomList = FakeDynamicRoomList(summaries = MutableStateFlow(listOf(aRoomSummary(roomId = A_ROOM_ID))))
        val dataSource = createDataSource(FakeRoomListService(createRoomListLambda = { roomList }, subscribeToVisibleRoomsLambda = subscribe))
        dataSource.launchIn(backgroundScope)
        runCurrent()

        launch { dataSource.updateVisibleRange(0..0) }
        launch { dataSource.updateVisibleRange(0..1) }
        advanceTimeBy(1.seconds)
        subscribe.assertions().isCalledOnce()
    }
}
