/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl

import ca.gureet.stonechat.features.inbox.impl.datasource.InboxDataSource
import ca.gureet.stonechat.features.inbox.impl.datasource.InboxRowFactory
import ca.gureet.stonechat.features.inbox.impl.model.InboxRowKind
import com.google.common.truth.Truth.assertThat
import io.element.android.features.invite.api.acceptdecline.AcceptDeclineInviteEvent
import io.element.android.features.invite.api.acceptdecline.AcceptDeclineInviteState
import io.element.android.features.invite.api.acceptdecline.anAcceptDeclineInviteState
import io.element.android.features.invite.api.toInviteData
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.dateformatter.test.FakeDateFormatter
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.eventformatter.test.FakeRoomLatestEventFormatter
import io.element.android.libraries.indicator.api.IndicatorService
import io.element.android.libraries.indicator.test.FakeIndicatorService
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.roomlist.RoomList
import io.element.android.libraries.matrix.test.AN_AVATAR_URL
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_USER_NAME
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.room.aRoomMember
import io.element.android.libraries.matrix.test.room.aRoomSummary
import io.element.android.libraries.matrix.test.roomlist.FakeDynamicRoomList
import io.element.android.libraries.matrix.test.roomlist.FakeRoomListService
import io.element.android.tests.testutils.WarmUpRule
import io.element.android.tests.testutils.consumeItemsUntilPredicate
import io.element.android.tests.testutils.lambda.assert
import io.element.android.tests.testutils.lambda.lambdaRecorder
import io.element.android.tests.testutils.lambda.value
import io.element.android.tests.testutils.test
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

class InboxPresenterTest {
    @get:Rule
    val warmUpRule = WarmUpRule()

    @Test
    fun `the inbox shows the skeleton until the first page, then the rows`() = runTest {
        val roomList = FakeDynamicRoomList()
        val presenter = createPresenter(FakeMatrixClient(roomListService = FakeRoomListService(createRoomListLambda = { roomList })))
        presenter.test {
            assertThat(awaitItem().content).isEqualTo(InboxContent.Loading)
            roomList.summaries.emit(listOf(aRoomSummary(roomId = A_ROOM_ID), aRoomSummary(roomId = A_ROOM_ID_2)))
            roomList.loadingState.emit(RoomList.LoadingState.Loaded(2))
            // The loading state can arrive before the new rows are built (off the main thread), as in Element's list,
            // so wait for the rows themselves.
            val state = consumeItemsUntilPredicate { (it.content as? InboxContent.Rows)?.rows?.isNotEmpty() == true }.last()
            val rows = (state.content as InboxContent.Rows).rows
            assertThat(rows.map { it.roomId }).containsExactly(A_ROOM_ID, A_ROOM_ID_2).inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `a loaded list with no rooms is the empty state`() = runTest {
        val roomList = FakeDynamicRoomList(loadingState = MutableStateFlow(RoomList.LoadingState.Loaded(0)))
        val presenter = createPresenter(FakeMatrixClient(roomListService = FakeRoomListService(createRoomListLambda = { roomList })))
        presenter.test {
            val state = consumeItemsUntilPredicate { it.content == InboxContent.Empty }.last()
            assertThat(state.content).isEqualTo(InboxContent.Empty)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the avatar button shows the user and the attention dot`() = runTest {
        val indicatorService = FakeIndicatorService()
        val client = FakeMatrixClient(userDisplayName = A_USER_NAME, userAvatarUrl = AN_AVATAR_URL)
        val presenter = createPresenter(client, indicatorService = indicatorService)
        presenter.test {
            val state = awaitItem()
            assertThat(state.currentUser.userId).isEqualTo(A_SESSION_ID)
            assertThat(state.currentUser.displayName).isEqualTo(A_USER_NAME)
            assertThat(state.showAvatarIndicator).isFalse()
            indicatorService.setShowRoomListTopBarIndicator(true)
            assertThat(consumeItemsUntilPredicate { it.showAvatarIndicator }.last().showAvatarIndicator).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `accept and decline go to the shared invite presenter, decline with confirmation and no block`() = runTest {
        val eventSink = lambdaRecorder { _: AcceptDeclineInviteEvent -> }
        val invite = aRoomSummary(roomId = A_ROOM_ID, currentUserMembership = CurrentUserMembership.INVITED, inviter = aRoomMember())
        val roomList = FakeDynamicRoomList(
            summaries = MutableStateFlow(listOf(invite)),
            loadingState = MutableStateFlow(RoomList.LoadingState.Loaded(1)),
        )
        val presenter = createPresenter(
            client = FakeMatrixClient(roomListService = FakeRoomListService(createRoomListLambda = { roomList })),
            acceptDeclineInvitePresenter = { anAcceptDeclineInviteState(eventSink = eventSink) },
        )
        presenter.test {
            val state = consumeItemsUntilPredicate { it.content is InboxContent.Rows }.last()
            val row = (state.content as InboxContent.Rows).rows.single()
            assertThat(row.kind).isEqualTo(InboxRowKind.INVITE)
            val inviteData = requireNotNull(row.inviteData)
            assertThat(inviteData).isEqualTo(invite.info.toInviteData())

            state.eventSink(InboxEvent.AcceptInvite(inviteData))
            state.eventSink(InboxEvent.DeclineInvite(inviteData))
            assert(eventSink)
                .isCalledExactly(2)
                .withSequence(
                    listOf(value(AcceptDeclineInviteEvent.AcceptInvite(inviteData))),
                    listOf(value(AcceptDeclineInviteEvent.DeclineInvite(inviteData, blockUser = false, shouldConfirm = true))),
                )
            cancelAndIgnoreRemainingEvents()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `a visible range subscribes to the visible rooms`() = runTest {
        val subscribe = lambdaRecorder { _: List<RoomId> -> }
        val roomList = FakeDynamicRoomList(
            summaries = MutableStateFlow(listOf(aRoomSummary(roomId = A_ROOM_ID))),
            loadingState = MutableStateFlow(RoomList.LoadingState.Loaded(1)),
        )
        val client = FakeMatrixClient(
            roomListService = FakeRoomListService(createRoomListLambda = { roomList }, subscribeToVisibleRoomsLambda = subscribe),
        )
        createPresenter(client).test {
            val state = consumeItemsUntilPredicate { it.content is InboxContent.Rows }.last()
            state.eventSink(InboxEvent.UpdateVisibleRange(0..0))
            advanceTimeBy(1.seconds)
            subscribe.assertions().isCalledOnce().with(value(listOf(A_ROOM_ID)))
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun TestScope.createPresenter(
        client: FakeMatrixClient = FakeMatrixClient(),
        indicatorService: IndicatorService = FakeIndicatorService(),
        acceptDeclineInvitePresenter: Presenter<AcceptDeclineInviteState> = Presenter { anAcceptDeclineInviteState() },
    ) = InboxPresenter(
        client = client,
        dataSource = InboxDataSource(
            roomListService = client.roomListService,
            rowFactory = InboxRowFactory(dateFormatter = FakeDateFormatter(), roomLatestEventFormatter = FakeRoomLatestEventFormatter()),
            dispatchers = testCoroutineDispatchers(),
            notificationSettingsService = client.notificationSettingsService,
            sessionCoroutineScope = backgroundScope,
            dateTimeObserver = FakeDateTimeObserver(),
        ),
        indicatorService = indicatorService,
        acceptDeclineInvitePresenter = acceptDeclineInvitePresenter,
        snackbarDispatcher = SnackbarDispatcher(),
    )
}
