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
import ca.gureet.stonechat.features.networks.api.ManualTag
import ca.gureet.stonechat.features.networks.api.NetworkBadge
import ca.gureet.stonechat.features.networks.api.OriginSource
import ca.gureet.stonechat.features.networks.test.FakeBridgeRegistry
import ca.gureet.stonechat.features.networks.test.FakeRoomOrigins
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
import io.element.android.libraries.matrix.api.roomlist.RoomListFilter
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
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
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

    @Test
    fun `M7 - the chips list the networks, and All is selected`() = runTest {
        val origins = FakeRoomOrigins(networks = listOf(WHATSAPP, TELEGRAM))
        createPresenter(roomOrigins = origins).test {
            val state = awaitItem()
            assertThat(state.chips.networks.map { it.name }).containsExactly("WhatsApp", "Telegram").inOrder()
            assertThat(state.chips.selection.isAll).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `M7 - the list keeps its filter until a chip is used`() = runTest {
        val roomList = FakeDynamicRoomList()
        val client = FakeMatrixClient(roomListService = FakeRoomListService(createRoomListLambda = { roomList }))
        createPresenter(client).test {
            awaitItem()
            advanceTimeBy(2.seconds)
            assertThat(roomList.currentFilter.value).isEqualTo(RoomListFilter.None)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `M7 - the chips make one filter, and All clears it`() = runTest {
        val filters = mutableListOf<RoomListFilter>()
        val roomList = FakeDynamicRoomList(updateFilterLambda = { filters += it })
        val client = FakeMatrixClient(roomListService = FakeRoomListService(createRoomListLambda = { roomList }))
        val origins = FakeRoomOrigins(badges = mapOf(A_ROOM_ID to WHATSAPP, A_ROOM_ID_2 to TELEGRAM), networks = listOf(WHATSAPP, TELEGRAM))
        createPresenter(client, roomOrigins = origins).test {
            awaitItem().eventSink(InboxEvent.ToggleUnreadChip)
            var state = consumeItemsUntilPredicate { it.chips.selection.unread }.last()
            state.eventSink(InboxEvent.SelectNetworkChip("whatsapp"))
            state = consumeItemsUntilPredicate { it.chips.selection.networkId == "whatsapp" }.last()
            assertThat(state.chips.selection.unread).isTrue()
            advanceTimeBy(2.seconds)
            state.eventSink(InboxEvent.ToggleUnreadChip)
            state = consumeItemsUntilPredicate { !it.chips.selection.unread }.last()
            advanceTimeBy(2.seconds)
            // A second tap on the selected network chip turns it off.
            state.eventSink(InboxEvent.SelectNetworkChip("whatsapp"))
            state = consumeItemsUntilPredicate { it.chips.selection.isAll }.last()
            advanceTimeBy(2.seconds)
            assertThat(filters).containsExactly(
                RoomListFilter.Unread,
                RoomListFilter.all(RoomListFilter.Unread, RoomListFilter.Identifiers(listOf(A_ROOM_ID))),
                RoomListFilter.Identifiers(listOf(A_ROOM_ID)),
                RoomListFilter.all(),
            ).inOrder()

            state.eventSink(InboxEvent.SelectNetworkChip("telegram"))
            state = consumeItemsUntilPredicate { it.chips.selection.networkId == "telegram" }.last()
            state.eventSink(InboxEvent.SelectAllChip)
            consumeItemsUntilPredicate { it.chips.selection.isAll }
            advanceTimeBy(2.seconds)
            assertThat(filters.last()).isEqualTo(RoomListFilter.all())
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `M7 - a network chip is applied again when its rooms grow, at most once a second`() = runTest {
        val filters = mutableListOf<RoomListFilter>()
        val roomList = FakeDynamicRoomList(updateFilterLambda = { filters += it })
        val client = FakeMatrixClient(roomListService = FakeRoomListService(createRoomListLambda = { roomList }))
        val origins = FakeRoomOrigins(badges = mapOf(A_ROOM_ID to WHATSAPP), networks = listOf(WHATSAPP))
        createPresenter(client, roomOrigins = origins).test {
            awaitItem().eventSink(InboxEvent.SelectNetworkChip("whatsapp"))
            consumeItemsUntilPredicate { it.chips.selection.networkId == "whatsapp" }
            advanceTimeBy(100.milliseconds)
            origins.badges.value = mapOf(A_ROOM_ID to WHATSAPP, A_ROOM_ID_2 to WHATSAPP)
            advanceTimeBy(100.milliseconds)
            assertThat(filters).hasSize(1)
            advanceTimeBy(2.seconds)
            assertThat(filters.last()).isEqualTo(RoomListFilter.Identifiers(listOf(A_ROOM_ID, A_ROOM_ID_2)))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `M7 - a selected network that goes away is unselected`() = runTest {
        val origins = FakeRoomOrigins(networks = listOf(WHATSAPP))
        createPresenter(roomOrigins = origins).test {
            awaitItem().eventSink(InboxEvent.SelectNetworkChip("whatsapp"))
            consumeItemsUntilPredicate { it.chips.selection.networkId == "whatsapp" }
            origins.networks.value = emptyList()
            consumeItemsUntilPredicate { it.chips.selection.isAll }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `M7 - with a chip on, an empty list is the filter's and not the empty account`() = runTest {
        val roomList = FakeDynamicRoomList(loadingState = MutableStateFlow(RoomList.LoadingState.Loaded(0)))
        val client = FakeMatrixClient(roomListService = FakeRoomListService(createRoomListLambda = { roomList }))
        createPresenter(client).test {
            consumeItemsUntilPredicate { it.content == InboxContent.Empty }.last().eventSink(InboxEvent.ToggleUnreadChip)
            val state = consumeItemsUntilPredicate { it.chips.selection.unread && it.content is InboxContent.Rows }.last()
            assertThat((state.content as InboxContent.Rows).rows).isEmpty()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `M7 - the row sheet shows the badge and its source, and a choice sets the tag and closes it`() = runTest {
        val roomList = FakeDynamicRoomList(
            summaries = MutableStateFlow(listOf(aRoomSummary(roomId = A_ROOM_ID, name = "Book club"))),
            loadingState = MutableStateFlow(RoomList.LoadingState.Loaded(1)),
        )
        val client = FakeMatrixClient(roomListService = FakeRoomListService(createRoomListLambda = { roomList }))
        val origins = FakeRoomOrigins(
            badges = mapOf(A_ROOM_ID to WHATSAPP),
            networks = listOf(WHATSAPP, TELEGRAM),
            sources = mutableMapOf(A_ROOM_ID to OriginSource.BRIDGE_INFO),
        )
        createPresenter(client, roomOrigins = origins).test {
            consumeItemsUntilPredicate { it.content is InboxContent.Rows && (it.content as InboxContent.Rows).rows.isNotEmpty() }
                .last()
                .eventSink(InboxEvent.ShowRowMenu(A_ROOM_ID))
            var state = consumeItemsUntilPredicate { it.rowMenu != null }.last()
            val menu = requireNotNull(state.rowMenu)
            assertThat(menu.name).isEqualTo("Book club")
            assertThat(menu.network?.name).isEqualTo("WhatsApp")
            assertThat(menu.source).isEqualTo(OriginSource.BRIDGE_INFO)
            assertThat(menu.manualTag).isNull()
            assertThat(menu.networkChoices.map { it.networkId }).containsExactly("whatsapp", "telegram").inOrder()
            assertThat(menu.canDetectAgain).isTrue()

            state.eventSink(InboxEvent.SetNetworkTag(A_ROOM_ID, ManualTag.Network("telegram")))
            state = consumeItemsUntilPredicate { it.rowMenu == null }.last()
            runCurrent()
            assertThat(origins.setManualCalls).containsExactly(A_ROOM_ID to ManualTag.Network("telegram"))

            // Automatic forgets the tag and asks again; so does "Detect again".
            state.eventSink(InboxEvent.SetNetworkTag(A_ROOM_ID, null))
            state.eventSink(InboxEvent.DetectAgain(A_ROOM_ID))
            runCurrent()
            assertThat(origins.detectAgainCalls).containsExactly(A_ROOM_ID, A_ROOM_ID)

            state.eventSink(InboxEvent.ShowRowMenu(A_ROOM_ID))
            state = consumeItemsUntilPredicate { it.rowMenu != null }.last()
            state.eventSink(InboxEvent.HideRowMenu)
            consumeItemsUntilPredicate { it.rowMenu == null }
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun TestScope.createPresenter(
        client: FakeMatrixClient = FakeMatrixClient(),
        indicatorService: IndicatorService = FakeIndicatorService(),
        acceptDeclineInvitePresenter: Presenter<AcceptDeclineInviteState> = Presenter { anAcceptDeclineInviteState() },
        roomOrigins: FakeRoomOrigins = FakeRoomOrigins(),
        bridgeRegistry: FakeBridgeRegistry = FakeBridgeRegistry(),
    ) = InboxPresenter(
        client = client,
        dataSource = InboxDataSource(
            roomListService = client.roomListService,
            rowFactory = InboxRowFactory(dateFormatter = FakeDateFormatter(), roomLatestEventFormatter = FakeRoomLatestEventFormatter()),
            dispatchers = testCoroutineDispatchers(),
            notificationSettingsService = client.notificationSettingsService,
            sessionCoroutineScope = backgroundScope,
            dateTimeObserver = FakeDateTimeObserver(),
            roomOrigins = roomOrigins,
            bridgeRegistry = bridgeRegistry,
        ),
        indicatorService = indicatorService,
        acceptDeclineInvitePresenter = acceptDeclineInvitePresenter,
        snackbarDispatcher = SnackbarDispatcher(),
        roomOrigins = roomOrigins,
    )
}

private val WHATSAPP = NetworkBadge(networkId = "whatsapp", name = "WhatsApp", iconMxcUrl = null)
private val TELEGRAM = NetworkBadge(networkId = "telegram", name = "Telegram", iconMxcUrl = null)
