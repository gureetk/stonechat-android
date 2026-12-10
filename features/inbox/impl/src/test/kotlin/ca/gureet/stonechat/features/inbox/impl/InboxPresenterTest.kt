/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl

import ca.gureet.stonechat.features.push.api.PushBanner
import ca.gureet.stonechat.features.push.test.FakePushStatusService
import ca.gureet.stonechat.features.inbox.impl.actions.InboxRoomActions
import ca.gureet.stonechat.features.inbox.impl.datasource.InboxDataSource
import ca.gureet.stonechat.features.inbox.impl.datasource.InboxFavouritesDataSource
import ca.gureet.stonechat.features.inbox.impl.datasource.InboxRequestsDataSource
import ca.gureet.stonechat.features.inbox.impl.datasource.InboxRowFactory
import ca.gureet.stonechat.features.inbox.impl.model.InboxBanner
import ca.gureet.stonechat.features.inbox.impl.model.InboxHeaderItem
import ca.gureet.stonechat.features.inbox.impl.search.InboxSearchEvent
import ca.gureet.stonechat.features.inbox.impl.search.InboxSearchPresenter
import ca.gureet.stonechat.features.inbox.impl.search.InboxSearchResults
import ca.gureet.stonechat.features.networks.api.ManualTag
import ca.gureet.stonechat.features.networks.api.NetworkBadge
import ca.gureet.stonechat.features.networks.api.OriginSource
import ca.gureet.stonechat.features.networks.test.FakeBridgeRegistry
import ca.gureet.stonechat.features.networks.test.FakeRoomOrigins
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.common.truth.Truth.assertThat
import io.element.android.features.invite.api.SeenInvitesStore
import io.element.android.features.invite.test.InMemorySeenInvitesStore
import io.element.android.features.leaveroom.api.LeaveRoomEvent
import io.element.android.features.leaveroom.api.LeaveRoomState
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.dateformatter.test.FakeDateFormatter
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.eventformatter.test.FakeRoomLatestEventFormatter
import io.element.android.libraries.fullscreenintent.api.FullScreenIntentPermissionsEvent
import io.element.android.libraries.fullscreenintent.api.FullScreenIntentPermissionsState
import io.element.android.libraries.fullscreenintent.api.aFullScreenIntentPermissionsState
import io.element.android.libraries.indicator.api.IndicatorService
import io.element.android.libraries.indicator.test.FakeIndicatorService
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.encryption.RecoveryState
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.room.RoomNotificationMode
import io.element.android.libraries.matrix.api.roomlist.RoomList
import io.element.android.libraries.matrix.api.roomlist.RoomListFilter
import io.element.android.libraries.matrix.api.sync.SyncState
import io.element.android.libraries.matrix.test.AN_AVATAR_URL
import io.element.android.libraries.matrix.test.A_ROOM_ID
import io.element.android.libraries.matrix.test.A_ROOM_ID_2
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.test.A_USER_NAME
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.encryption.FakeEncryptionService
import io.element.android.libraries.matrix.test.room.FakeBaseRoom
import io.element.android.libraries.matrix.test.room.aRoomMember
import io.element.android.libraries.matrix.test.room.aRoomSummary
import io.element.android.libraries.matrix.test.roomlist.FakeDynamicRoomList
import io.element.android.libraries.matrix.test.roomlist.FakeRoomListService
import io.element.android.libraries.matrix.test.sync.FakeSyncService
import io.element.android.libraries.push.api.battery.BatteryOptimizationEvent
import io.element.android.libraries.push.api.battery.BatteryOptimizationState
import io.element.android.libraries.push.api.battery.aBatteryOptimizationState
import io.element.android.libraries.preferences.test.InMemorySessionPreferencesStore
import io.element.android.libraries.push.test.notifications.FakeNotificationCleaner
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.tests.testutils.WarmUpRule
import io.element.android.tests.testutils.consumeItemsUntilPredicate
import io.element.android.tests.testutils.consumeItemsUntilTimeout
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
    fun `M8a - the main list is joined chats and the grid joined favourites from the start`() = runTest {
        val roomList = FakeDynamicRoomList()
        val favouritesList = FakeDynamicRoomList()
        val client = FakeMatrixClient(roomListService = FakeRoomListService(createRoomListLambda = { roomList }))
        createPresenter(client, favouritesRoomList = favouritesList).test {
            awaitItem()
            advanceTimeBy(2.seconds)
            assertThat(roomList.currentFilter.value).isEqualTo(RoomListFilter.all(RoomListFilter.Joined))
            assertThat(favouritesList.currentFilter.value).isEqualTo(RoomListFilter.all(RoomListFilter.Joined, RoomListFilter.Favorite))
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
            // M8a: every filter keeps joined chats only (the first, for All, may be cancelled by the first chip).
            assertThat(filters).containsAtLeast(
                RoomListFilter.all(RoomListFilter.Joined, RoomListFilter.Unread),
                RoomListFilter.all(RoomListFilter.Joined, RoomListFilter.Unread, RoomListFilter.Identifiers(listOf(A_ROOM_ID))),
                RoomListFilter.all(RoomListFilter.Joined, RoomListFilter.Identifiers(listOf(A_ROOM_ID))),
                RoomListFilter.all(RoomListFilter.Joined),
            ).inOrder()

            state.eventSink(InboxEvent.SelectNetworkChip("telegram"))
            state = consumeItemsUntilPredicate { it.chips.selection.networkId == "telegram" }.last()
            state.eventSink(InboxEvent.SelectAllChip)
            consumeItemsUntilPredicate { it.chips.selection.isAll }
            advanceTimeBy(2.seconds)
            assertThat(filters.last()).isEqualTo(RoomListFilter.all(RoomListFilter.Joined))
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
            assertThat(filters.count { it.hasIdentifiers() }).isEqualTo(1)
            advanceTimeBy(2.seconds)
            assertThat(filters.last())
                .isEqualTo(RoomListFilter.all(RoomListFilter.Joined, RoomListFilter.Identifiers(listOf(A_ROOM_ID, A_ROOM_ID_2))))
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
            consumeItemsUntilPredicate { (it.content as? InboxContent.Rows)?.rows?.isNotEmpty() == true }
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

    @Test
    fun `M8a - the Requests row counts the invites, shows the dot while one is unseen, and goes with the last`() = runTest {
        val requests = MutableStateFlow(
            listOf(
                aRoomSummary(roomId = A_ROOM_ID, currentUserMembership = CurrentUserMembership.INVITED, inviter = aRoomMember()),
                aRoomSummary(roomId = A_ROOM_ID_2, currentUserMembership = CurrentUserMembership.INVITED, inviter = aRoomMember()),
            )
        )
        val seen = InMemorySeenInvitesStore(initialRoomIds = setOf(A_ROOM_ID))
        createPresenter(requestsRoomList = FakeDynamicRoomList(summaries = requests), seenInvitesStore = seen).test {
            assertThat(awaitItem().requests).isNull()
            var state = consumeItemsUntilPredicate { it.requests?.count == 2 }.last()
            assertThat(state.requests).isEqualTo(InboxRequests(count = 2, hasUnseen = true))
            assertThat(state.headerItems).containsExactly(InboxHeaderItem.REQUESTS, InboxHeaderItem.CHIPS).inOrder()
            seen.markAsSeen(A_ROOM_ID_2)
            state = consumeItemsUntilPredicate { it.requests?.hasUnseen == false }.last()
            assertThat(state.requests?.count).isEqualTo(2)
            requests.value = emptyList()
            state = consumeItemsUntilPredicate { it.requests == null }.last()
            assertThat(state.headerItems).containsExactly(InboxHeaderItem.CHIPS)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `M8a - favourites are in the state, and a favourite's sheet takes its name from the grid`() = runTest {
        val favourites = FakeDynamicRoomList(
            summaries = MutableStateFlow(listOf(aRoomSummary(roomId = A_ROOM_ID_2, name = "Family", isFavorite = true))),
        )
        createPresenter(favouritesRoomList = favourites).test {
            var state = consumeItemsUntilPredicate { it.favourites.isNotEmpty() }.last()
            assertThat(state.favourites.map { it.roomId }).containsExactly(A_ROOM_ID_2)
            assertThat(state.headerItems).containsExactly(InboxHeaderItem.FAVOURITES, InboxHeaderItem.CHIPS).inOrder()
            state.eventSink(InboxEvent.ShowRowMenu(A_ROOM_ID_2))
            state = consumeItemsUntilPredicate { it.rowMenu != null }.last()
            assertThat(state.rowMenu?.name).isEqualTo("Family")
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `M8a - the offline banner shows while offline, cannot be dismissed, and goes when back online`() = runTest {
        val syncService = FakeSyncService(initialSyncState = SyncState.Offline)
        createPresenter(FakeMatrixClient(syncService = syncService)).test {
            var state = consumeItemsUntilPredicate { it.banner == InboxBanner.OFFLINE }.last()
            assertThat(state.headerItems.first()).isEqualTo(InboxHeaderItem.BANNER)
            state.eventSink(InboxEvent.DismissBanner(InboxBanner.OFFLINE))
            assertThat(consumeItemsUntilTimeout().all { it.banner == InboxBanner.OFFLINE }).isTrue()
            syncService.emitSyncState(SyncState.Running)
            state = consumeItemsUntilPredicate { it.banner == null }.last()
            assertThat(state.headerItems).containsExactly(InboxHeaderItem.CHIPS)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `M8a - the recovery banners follow the recovery state, and dismissing hides them for the session`() = runTest {
        val encryptionService = FakeEncryptionService()
        createPresenter(FakeMatrixClient(encryptionService = encryptionService)).test {
            assertThat(awaitItem().banner).isNull()
            encryptionService.emitRecoveryState(RecoveryState.DISABLED)
            consumeItemsUntilPredicate { it.banner == InboxBanner.SET_UP_RECOVERY }
            encryptionService.emitRecoveryState(RecoveryState.INCOMPLETE)
            val state = consumeItemsUntilPredicate { it.banner == InboxBanner.CONFIRM_RECOVERY_KEY }.last()
            state.eventSink(InboxEvent.DismissBanner(InboxBanner.CONFIRM_RECOVERY_KEY))
            consumeItemsUntilPredicate { it.banner == null }
            encryptionService.emitRecoveryState(RecoveryState.DISABLED)
            assertThat(consumeItemsUntilTimeout().none { it.banner != null }).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `M14 - the push banner shows after the recovery banner, and closing it lasts for the session`() = runTest {
        val encryptionService = FakeEncryptionService()
        val pushStatusService = FakePushStatusService(initialBanner = PushBanner.NotSetUp)
        createPresenter(
            client = FakeMatrixClient(encryptionService = encryptionService),
            pushStatusService = pushStatusService,
            // The full-screen-intent banner would come after the push banner.
            fullScreenIntentPermissionsPresenter = { aFullScreenIntentPermissionsState(permissionGranted = false, shouldDisplay = true) },
        ).test {
            encryptionService.emitRecoveryState(RecoveryState.DISABLED)
            var state = consumeItemsUntilPredicate { it.banner == InboxBanner.SET_UP_RECOVERY }.last()
            state.eventSink(InboxEvent.DismissBanner(InboxBanner.SET_UP_RECOVERY))
            state = consumeItemsUntilPredicate { it.banner == InboxBanner.PUSH_NOT_SET_UP }.last()
            pushStatusService.banner.value = PushBanner.DistributorGone
            state = consumeItemsUntilPredicate { it.banner == InboxBanner.PUSH_DISTRIBUTOR_GONE }.last()
            // The view navigates; the presenter has nothing to do for the button.
            state.eventSink(InboxEvent.BannerAction(InboxBanner.PUSH_DISTRIBUTOR_GONE))
            state.eventSink(InboxEvent.DismissBanner(InboxBanner.PUSH_DISTRIBUTOR_GONE))
            consumeItemsUntilPredicate { it.banner == InboxBanner.FULL_SCREEN_INTENT }
            pushStatusService.banner.value = PushBanner.NotificationsOff
            assertThat(consumeItemsUntilTimeout().none { it.banner?.isPush == true }).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `M8a - the permission banners show in order and send their own events`() = runTest {
        val fullScreenEvents = mutableListOf<FullScreenIntentPermissionsEvent>()
        val batteryEvents = mutableListOf<BatteryOptimizationEvent>()
        var showFullScreen by mutableStateOf(true)
        createPresenter(
            fullScreenIntentPermissionsPresenter = {
                aFullScreenIntentPermissionsState(permissionGranted = false, shouldDisplay = showFullScreen, eventSink = { fullScreenEvents += it })
            },
            batteryOptimizationPresenter = { aBatteryOptimizationState(shouldDisplayBanner = true, eventSink = { batteryEvents += it }) },
        ).test {
            var state = consumeItemsUntilPredicate { it.banner == InboxBanner.FULL_SCREEN_INTENT }.last()
            state.eventSink(InboxEvent.BannerAction(InboxBanner.FULL_SCREEN_INTENT))
            state.eventSink(InboxEvent.DismissBanner(InboxBanner.FULL_SCREEN_INTENT))
            assertThat(fullScreenEvents).containsExactly(FullScreenIntentPermissionsEvent.OpenSettings, FullScreenIntentPermissionsEvent.Dismiss).inOrder()
            showFullScreen = false
            state = consumeItemsUntilPredicate { it.banner == InboxBanner.BATTERY_OPTIMIZATION }.last()
            state.eventSink(InboxEvent.BannerAction(InboxBanner.BATTERY_OPTIMIZATION))
            state.eventSink(InboxEvent.DismissBanner(InboxBanner.BATTERY_OPTIMIZATION))
            assertThat(batteryEvents)
                .containsExactly(BatteryOptimizationEvent.RequestDisableOptimizations, BatteryOptimizationEvent.Dismiss)
                .inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `M8b - the sheet's items follow the chat's row`() = runTest {
        val summaries = MutableStateFlow(
            listOf(aRoomSummary(roomId = A_ROOM_ID, name = "Book club", numUnreadMessages = 2, isFavorite = true)),
        )
        val roomList = FakeDynamicRoomList(summaries = summaries, loadingState = MutableStateFlow(RoomList.LoadingState.Loaded(1)))
        val client = FakeMatrixClient(roomListService = FakeRoomListService(createRoomListLambda = { roomList }))
        createPresenter(client).test {
            consumeItemsUntilPredicate { (it.content as? InboxContent.Rows)?.rows?.isNotEmpty() == true }
                .last()
                .eventSink(InboxEvent.ShowRowMenu(A_ROOM_ID))
            var menu = requireNotNull(consumeItemsUntilPredicate { it.rowMenu != null }.last().rowMenu)
            assertThat(menu.hasNewContent).isTrue()
            assertThat(menu.isFavorite).isTrue()
            assertThat(menu.isMuted).isFalse()
            // The room changes while the sheet is open: the items follow.
            summaries.value = listOf(
                aRoomSummary(roomId = A_ROOM_ID, name = "Book club", isFavorite = false, userDefinedNotificationMode = RoomNotificationMode.MUTE),
            )
            menu = requireNotNull(consumeItemsUntilPredicate { it.rowMenu?.isMuted == true }.last().rowMenu)
            assertThat(menu.hasNewContent).isFalse()
            assertThat(menu.isFavorite).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `M8b - mark as unread and mute close the sheet and act on the room, the favourite switch leaves it open`() = runTest {
        val favouriteCalls = mutableListOf<Boolean>()
        val room = FakeBaseRoom(setIsFavoriteResult = { favouriteCalls += it; Result.success(Unit) })
        val client = FakeMatrixClient().apply { givenGetRoomResult(A_ROOM_ID, room) }
        createPresenter(client).test {
            awaitItem().eventSink(InboxEvent.ShowRowMenu(A_ROOM_ID))
            var state = consumeItemsUntilPredicate { it.rowMenu != null }.last()
            state.eventSink(InboxEvent.SetFavourite(A_ROOM_ID, isFavourite = true))
            runCurrent()
            assertThat(favouriteCalls).containsExactly(true)
            assertThat(expectMostRecentItem().rowMenu).isNotNull()

            state.eventSink(InboxEvent.MarkAsUnread(A_ROOM_ID))
            state = consumeItemsUntilPredicate { it.rowMenu == null }.last()
            runCurrent()
            assertThat(room.setUnreadFlagCalls).containsExactly(true)

            state.eventSink(InboxEvent.MarkAsRead(A_ROOM_ID))
            runCurrent()
            assertThat(room.setUnreadFlagCalls).containsExactly(true, false).inOrder()

            state.eventSink(InboxEvent.ShowRowMenu(A_ROOM_ID))
            state = consumeItemsUntilPredicate { it.rowMenu != null }.last()
            state.eventSink(InboxEvent.SetMuted(A_ROOM_ID, isMuted = true))
            consumeItemsUntilPredicate { it.rowMenu == null }
            runCurrent()
            val mode = client.notificationSettingsService.getRoomNotificationSettings(A_ROOM_ID, isEncrypted = false, isOneToOne = false)
            assertThat(mode.getOrThrow().mode).isEqualTo(RoomNotificationMode.MUTE)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `M8b - an action that fails shows a snackbar`() = runTest {
        // No room: the action cannot find it.
        createPresenter().test {
            awaitItem().eventSink(InboxEvent.MarkAsUnread(A_ROOM_ID))
            val state = consumeItemsUntilPredicate { it.snackbarMessage != null }.last()
            assertThat(state.snackbarMessage?.messageResId).isEqualTo(CommonStrings.error_unknown)
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `M8b - leave closes the sheet and starts Element's leave flow with its confirmation`() = runTest {
        val leaveEvents = mutableListOf<LeaveRoomEvent>()
        createPresenter(leaveRoomEvents = leaveEvents).test {
            awaitItem().eventSink(InboxEvent.ShowRowMenu(A_ROOM_ID))
            val state = consumeItemsUntilPredicate { it.rowMenu != null }.last()
            state.eventSink(InboxEvent.LeaveRoom(A_ROOM_ID))
            consumeItemsUntilPredicate { it.rowMenu == null }
            // After picking new owners, the node leaves without asking again.
            state.eventSink(InboxEvent.LeaveRoom(A_ROOM_ID_2, needsConfirmation = false))
            assertThat(leaveEvents).containsExactly(
                LeaveRoomEvent.LeaveRoom(A_ROOM_ID, needsConfirmation = true),
                LeaveRoomEvent.LeaveRoom(A_ROOM_ID_2, needsConfirmation = false),
            ).inOrder()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `M8b - the search is in the inbox's state, and a result's sheet takes its name from the results`() = runTest {
        val searchSummaries = MutableStateFlow(listOf(aRoomSummary(roomId = A_ROOM_ID_2, name = "Climbing club")))
        createPresenter(searchRoomList = FakeDynamicRoomList(summaries = searchSummaries)).test {
            var state = awaitItem()
            assertThat(state.search.isActive).isFalse()
            state.search.eventSink(InboxSearchEvent.Open)
            state = consumeItemsUntilPredicate { it.search.isActive }.last()
            state.search.queryState.edit { replace(0, length, "club") }
            advanceTimeBy(1.seconds)
            state = consumeItemsUntilPredicate { (it.search.results as? InboxSearchResults.Rows)?.rows?.isNotEmpty() == true }.last()
            state.eventSink(InboxEvent.ShowRowMenu(A_ROOM_ID_2))
            state = consumeItemsUntilPredicate { it.rowMenu != null }.last()
            assertThat(state.rowMenu?.name).isEqualTo("Climbing club")
            cancelAndIgnoreRemainingEvents()
        }
    }

    private fun TestScope.createPresenter(
        client: FakeMatrixClient = FakeMatrixClient(),
        indicatorService: IndicatorService = FakeIndicatorService(),
        roomOrigins: FakeRoomOrigins = FakeRoomOrigins(),
        bridgeRegistry: FakeBridgeRegistry = FakeBridgeRegistry(),
        requestsRoomList: FakeDynamicRoomList = FakeDynamicRoomList(),
        favouritesRoomList: FakeDynamicRoomList = FakeDynamicRoomList(),
        seenInvitesStore: SeenInvitesStore = InMemorySeenInvitesStore(),
        fullScreenIntentPermissionsPresenter: Presenter<FullScreenIntentPermissionsState> = Presenter { aFullScreenIntentPermissionsState() },
        batteryOptimizationPresenter: Presenter<BatteryOptimizationState> = Presenter { aBatteryOptimizationState() },
        searchRoomList: FakeDynamicRoomList = FakeDynamicRoomList(),
        leaveRoomEvents: MutableList<LeaveRoomEvent> = mutableListOf(),
        pushStatusService: FakePushStatusService = FakePushStatusService(),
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
        snackbarDispatcher = SnackbarDispatcher(),
        roomOrigins = roomOrigins,
        requestsDataSource = InboxRequestsDataSource(
            roomListService = FakeRoomListService(createRoomListLambda = { requestsRoomList }),
            rowFactory = InboxRowFactory(dateFormatter = FakeDateFormatter(), roomLatestEventFormatter = FakeRoomLatestEventFormatter()),
            dispatchers = testCoroutineDispatchers(),
            sessionCoroutineScope = backgroundScope,
            roomOrigins = roomOrigins,
            bridgeRegistry = bridgeRegistry,
        ),
        favouritesDataSource = InboxFavouritesDataSource(
            roomListService = FakeRoomListService(createRoomListLambda = { favouritesRoomList }),
            rowFactory = InboxRowFactory(dateFormatter = FakeDateFormatter(), roomLatestEventFormatter = FakeRoomLatestEventFormatter()),
            dispatchers = testCoroutineDispatchers(),
            sessionCoroutineScope = backgroundScope,
            roomOrigins = roomOrigins,
            bridgeRegistry = bridgeRegistry,
        ),
        seenInvitesStore = seenInvitesStore,
        fullScreenIntentPermissionsPresenter = fullScreenIntentPermissionsPresenter,
        batteryOptimizationPresenter = batteryOptimizationPresenter,
        searchPresenter = InboxSearchPresenter(
            roomListService = FakeRoomListService(createRoomListLambda = { searchRoomList }),
            rowFactory = InboxRowFactory(dateFormatter = FakeDateFormatter(), roomLatestEventFormatter = FakeRoomLatestEventFormatter()),
            dispatchers = testCoroutineDispatchers(),
            roomOrigins = roomOrigins,
            bridgeRegistry = bridgeRegistry,
        ),
        roomActions = InboxRoomActions(
            client = client,
            notificationCleaner = FakeNotificationCleaner(clearMessagesForRoomLambda = { _, _ -> }),
            sessionPreferencesStore = InMemorySessionPreferencesStore(),
            dispatchers = testCoroutineDispatchers(),
        ),
        leaveRoomPresenter = Presenter { RecordingLeaveRoomState(leaveRoomEvents) },
        pushStatusService = pushStatusService,
    )
}

/** Element's leave state, recording what the inbox asks of it. */
private class RecordingLeaveRoomState(private val events: MutableList<LeaveRoomEvent>) : LeaveRoomState {
    override val eventSink: (LeaveRoomEvent) -> Unit = { events += it }
}

private fun RoomListFilter.hasIdentifiers(): Boolean =
    this is RoomListFilter.Identifiers || (this is RoomListFilter.All && filters.any { it is RoomListFilter.Identifiers })

private val WHATSAPP = NetworkBadge(networkId = "whatsapp", name = "WhatsApp", iconMxcUrl = null)
private val TELEGRAM = NetworkBadge(networkId = "telegram", name = "Telegram", iconMxcUrl = null)
