/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.requests

import ca.gureet.stonechat.features.inbox.impl.datasource.InboxRequestsDataSource
import ca.gureet.stonechat.features.inbox.impl.datasource.InboxRowFactory
import ca.gureet.stonechat.features.networks.test.FakeBridgeRegistry
import ca.gureet.stonechat.features.networks.test.FakeRoomOrigins
import com.google.common.truth.Truth.assertThat
import io.element.android.features.invite.api.acceptdecline.AcceptDeclineInviteEvent
import io.element.android.features.invite.api.acceptdecline.AcceptDeclineInviteState
import io.element.android.features.invite.api.acceptdecline.anAcceptDeclineInviteState
import io.element.android.features.invite.api.toInviteData
import io.element.android.features.invite.test.InMemorySeenInvitesStore
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.dateformatter.test.FakeDateFormatter
import io.element.android.libraries.eventformatter.test.FakeRoomLatestEventFormatter
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RequestsPresenterTest {
    @get:Rule
    val warmUpRule = WarmUpRule()

    private val invite1 = aRoomSummary(roomId = A_ROOM_ID, currentUserMembership = CurrentUserMembership.INVITED, inviter = aRoomMember())
    private val invite2 = aRoomSummary(roomId = A_ROOM_ID_2, currentUserMembership = CurrentUserMembership.INVITED, inviter = aRoomMember())

    @Test
    fun `the screen lists the invites and marks every one shown as seen`() = runTest {
        val summaries = MutableStateFlow(listOf(invite1))
        val seen = InMemorySeenInvitesStore()
        createPresenter(summaries, seen).test {
            assertThat(awaitItem().rows).isNull()
            var state = consumeItemsUntilPredicate { it.rows?.isNotEmpty() == true }.last()
            assertThat(state.rows?.map { it.roomId }).containsExactly(A_ROOM_ID)
            runCurrent()
            assertThat(seen.seenRoomIds().first()).containsExactly(A_ROOM_ID)
            // A new invite while the screen is open is seen too.
            summaries.value = listOf(invite2, invite1)
            state = consumeItemsUntilPredicate { it.rows?.size == 2 }.last()
            assertThat(state.rows?.map { it.roomId }).containsExactly(A_ROOM_ID_2, A_ROOM_ID).inOrder()
            runCurrent()
            assertThat(seen.seenRoomIds().first()).containsExactly(A_ROOM_ID, A_ROOM_ID_2)
            // The last one goes: the empty line.
            summaries.value = emptyList()
            consumeItemsUntilPredicate { it.rows?.isEmpty() == true }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `accept and decline go to the shared invite presenter, decline with confirmation and no block`() = runTest {
        val eventSink = lambdaRecorder { _: AcceptDeclineInviteEvent -> }
        createPresenter(
            summaries = MutableStateFlow(listOf(invite1)),
            acceptDeclineInvitePresenter = { anAcceptDeclineInviteState(eventSink = eventSink) },
        ).test {
            val state = consumeItemsUntilPredicate { it.rows?.isNotEmpty() == true }.last()
            val inviteData = requireNotNull(state.rows?.single()?.inviteData)
            assertThat(inviteData).isEqualTo(invite1.info.toInviteData())
            state.eventSink(RequestsEvent.AcceptInvite(inviteData))
            state.eventSink(RequestsEvent.DeclineInvite(inviteData))
            assert(eventSink)
                .isCalledExactly(2)
                .withSequence(
                    listOf(value(AcceptDeclineInviteEvent.AcceptInvite(inviteData))),
                    listOf(value(AcceptDeclineInviteEvent.DeclineInvite(inviteData, blockUser = false, shouldConfirm = true))),
                )
            cancelAndIgnoreRemainingEvents()
        }
    }

    // The inbox presenter launches the data source in the app; here the test does.
    private fun TestScope.createPresenter(
        summaries: MutableStateFlow<List<RoomSummary>>,
        seenInvitesStore: InMemorySeenInvitesStore = InMemorySeenInvitesStore(),
        acceptDeclineInvitePresenter: Presenter<AcceptDeclineInviteState> = Presenter { anAcceptDeclineInviteState() },
    ): RequestsPresenter {
        val dataSource = InboxRequestsDataSource(
            roomListService = FakeRoomListService(createRoomListLambda = { FakeDynamicRoomList(summaries = summaries) }),
            rowFactory = InboxRowFactory(dateFormatter = FakeDateFormatter(), roomLatestEventFormatter = FakeRoomLatestEventFormatter()),
            dispatchers = testCoroutineDispatchers(),
            sessionCoroutineScope = backgroundScope,
            roomOrigins = FakeRoomOrigins(),
            bridgeRegistry = FakeBridgeRegistry(),
        )
        dataSource.launchIn(backgroundScope)
        return RequestsPresenter(
            client = FakeMatrixClient(),
            requestsDataSource = dataSource,
            seenInvitesStore = seenInvitesStore,
            acceptDeclineInvitePresenter = acceptDeclineInvitePresenter,
        )
    }
}
