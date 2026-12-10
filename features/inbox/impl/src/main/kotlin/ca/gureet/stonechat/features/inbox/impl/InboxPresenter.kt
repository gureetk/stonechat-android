/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import ca.gureet.stonechat.features.inbox.impl.actions.InboxRoomActions
import ca.gureet.stonechat.features.inbox.impl.datasource.InboxDataSource
import ca.gureet.stonechat.features.inbox.impl.datasource.InboxFavouritesDataSource
import ca.gureet.stonechat.features.inbox.impl.datasource.InboxRequestsDataSource
import ca.gureet.stonechat.features.inbox.impl.datasource.toInboxNetwork
import ca.gureet.stonechat.features.inbox.impl.model.InboxBanner
import ca.gureet.stonechat.features.inbox.impl.model.InboxBanners
import ca.gureet.stonechat.features.push.api.PushBanner
import ca.gureet.stonechat.features.push.api.PushStatusService
import ca.gureet.stonechat.features.inbox.impl.model.InboxChip
import ca.gureet.stonechat.features.inbox.impl.model.InboxChipSelection
import ca.gureet.stonechat.features.inbox.impl.model.InboxChips
import ca.gureet.stonechat.features.inbox.impl.model.InboxFilters
import ca.gureet.stonechat.features.inbox.impl.model.InboxRow
import ca.gureet.stonechat.features.inbox.impl.search.InboxSearchPresenter
import ca.gureet.stonechat.features.inbox.impl.search.InboxSearchResults
import ca.gureet.stonechat.features.networks.api.RoomOrigins
import dev.zacsweers.metro.Inject
import io.element.android.features.invite.api.SeenInvitesStore
import io.element.android.features.leaveroom.api.LeaveRoomEvent
import io.element.android.features.leaveroom.api.LeaveRoomState
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarMessage
import io.element.android.libraries.designsystem.utils.snackbar.collectSnackbarMessageAsState
import io.element.android.libraries.fullscreenintent.api.FullScreenIntentPermissionsEvent
import io.element.android.libraries.fullscreenintent.api.FullScreenIntentPermissionsState
import io.element.android.libraries.indicator.api.IndicatorService
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.roomlist.RoomList
import io.element.android.libraries.push.api.battery.BatteryOptimizationEvent
import io.element.android.libraries.push.api.battery.BatteryOptimizationState
import io.element.android.libraries.ui.strings.CommonStrings
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import timber.log.Timber

/** M7: a network chip's filter is applied again at most this often while its rooms are being found. */
internal const val FILTER_REAPPLY_INTERVAL_MS = 1_000L

@Inject
class InboxPresenter(
    private val client: MatrixClient,
    private val dataSource: InboxDataSource,
    private val indicatorService: IndicatorService,
    private val snackbarDispatcher: SnackbarDispatcher,
    private val roomOrigins: RoomOrigins,
    // M8a: Requests, favourites and the banners.
    private val requestsDataSource: InboxRequestsDataSource,
    private val favouritesDataSource: InboxFavouritesDataSource,
    private val seenInvitesStore: SeenInvitesStore,
    private val fullScreenIntentPermissionsPresenter: Presenter<FullScreenIntentPermissionsState>,
    private val batteryOptimizationPresenter: Presenter<BatteryOptimizationState>,
    // M8b: search, the sheet's actions and Element's leave flow.
    private val searchPresenter: InboxSearchPresenter,
    private val roomActions: InboxRoomActions,
    private val leaveRoomPresenter: Presenter<LeaveRoomState>,
    // M14: the push banner.
    private val pushStatusService: PushStatusService,
) : Presenter<InboxState> {
    @Composable
    override fun present(): InboxState {
        val coroutineScope = rememberCoroutineScope()
        val searchState = searchPresenter.present()
        val leaveRoomState = leaveRoomPresenter.present()

        LaunchedEffect(Unit) {
            dataSource.launchIn(this)
        }
        // M8a: this presenter lives as long as the inbox flow, so the Requests screen reads the rows launched here.
        LaunchedEffect(Unit) {
            requestsDataSource.launchIn(this)
        }
        LaunchedEffect(Unit) {
            favouritesDataSource.launchIn(this)
        }
        LaunchedEffect(Unit) {
            // Refresh the profile, as Element's home does.
            client.getUserProfile()
        }

        val currentUser by client.userProfile.collectAsState()
        val showAvatarIndicator by indicatorService.showRoomListTopBarIndicator()
        val snackbarMessage by snackbarDispatcher.collectSnackbarMessageAsState()
        val rows by produceState<ImmutableList<InboxRow>?>(initialValue = null) {
            dataSource.rows.collect { value = it }
        }
        val loadingState by dataSource.loadingState.collectAsState()

        // M7: the chips and the filter they make.
        val networks by roomOrigins.networks.collectAsState()
        val badges by roomOrigins.badges.collectAsState()
        var selection by remember { mutableStateOf(InboxChipSelection()) }
        // A network that is gone (its bridge removed) leaves the selection.
        LaunchedEffect(networks, selection.networkId) {
            val selectedNetworkId = selection.networkId
            if (selectedNetworkId != null && networks.none { it.networkId == selectedNetworkId }) {
                selection = selection.copy(networkId = null)
            }
        }
        // M8a: the main list is joined chats only from the start, and the favourites follow the same chips.
        LaunchedEffect(selection) {
            val networkId = selection.networkId
            if (networkId == null) {
                applyFilters(selection, emptySet())
                return@LaunchedEffect
            }
            // The network's rooms grow while the tree is walked and rooms resolve: apply the filter again, at most once a second.
            roomOrigins.badges
                .map { roomOrigins.roomsOf(networkId) }
                .distinctUntilChanged()
                .conflate()
                .collect { rooms ->
                    applyFilters(selection, rooms)
                    delay(FILTER_REAPPLY_INTERVAL_MS)
                }
        }
        val chips = InboxChips(
            networks = networks.map { InboxChip(networkId = it.networkId, name = it.name) }.toImmutableList(),
            selection = selection,
        )

        // M8a: the favourites grid and the Requests row.
        val favourites by produceState<ImmutableList<InboxRow>>(initialValue = persistentListOf()) {
            favouritesDataSource.rows.collect { value = it }
        }
        val requestRows by produceState<ImmutableList<InboxRow>>(initialValue = persistentListOf()) {
            requestsDataSource.rows.collect { value = it }
        }
        val seenInvites by remember { seenInvitesStore.seenRoomIds() }.collectAsState(initial = emptySet())
        val requests = requestRows.takeIf { it.isNotEmpty() }?.let { invites ->
            InboxRequests(count = invites.size, hasUnseen = invites.any { it.roomId !in seenInvites })
        }

        // M8a: the banner.
        val isOnline by client.syncService.isOnline.collectAsState()
        val recoveryState by client.encryptionService.recoveryStateStateFlow.collectAsState()
        var securityBannerDismissed by rememberSaveable { mutableStateOf(false) }
        val fullScreenIntentPermissionsState = fullScreenIntentPermissionsPresenter.present()
        val batteryOptimizationState = batteryOptimizationPresenter.present()
        // M14: closing the push banner lasts for the session, as the recovery banners' does. "Not now" is the push status's.
        val pushBanner by remember { pushStatusService.banner }.collectAsState(initial = null as PushBanner?)
        var pushBannerDismissed by rememberSaveable { mutableStateOf(false) }
        val banner = InboxBanners.pick(
            isOnline = isOnline,
            recoveryState = recoveryState,
            securityBannerDismissed = securityBannerDismissed,
            showFullScreenIntentBanner = fullScreenIntentPermissionsState.shouldDisplayBanner,
            showBatteryOptimizationBanner = batteryOptimizationState.shouldDisplayBanner,
            pushBanner = pushBanner.takeUnless { pushBannerDismissed },
        )

        // M7: the long-press sheet. M8a: also from the favourites grid.
        var menuRoomId by remember { mutableStateOf<RoomId?>(null) }
        // M8b: also from the search results. The row is looked up again on every change, so the items follow the room.
        val rowMenu = menuRoomId?.let { roomId ->
            val row = rows?.firstOrNull { it.roomId == roomId }
                ?: favourites.firstOrNull { it.roomId == roomId }
                ?: (searchState.results as? InboxSearchResults.Rows)?.rows?.firstOrNull { it.roomId == roomId }
            InboxRowMenu(
                roomId = roomId,
                name = row?.name,
                network = badges[roomId]?.toInboxNetwork(),
                source = roomOrigins.sourceOf(roomId),
                manualTag = roomOrigins.manualTagOf(roomId),
                networkChoices = chips.networks,
                hasNewContent = row?.hasNewContent ?: false,
                isFavorite = row?.isFavorite ?: false,
                isMuted = row?.isMuted ?: false,
                isDm = row?.isDm ?: false,
            )
        }

        // M8b: an action runs after the sheet has closed; a failure shows a snackbar, as M5 does for invites.
        fun runAction(name: String, roomId: RoomId, action: suspend () -> Result<Unit>) {
            coroutineScope.launch {
                action().onFailure {
                    Timber.e(it, "Inbox action $name failed for $roomId")
                    snackbarDispatcher.post(SnackbarMessage(CommonStrings.error_unknown))
                }
            }
        }

        // The same order as Element's room list: an empty loaded list wins, then the skeleton until rows arrive.
        // M7: with a chip on, an empty list is the filter's (a line and "Show all"), never the empty account.
        val content = when {
            selection.isAll && (loadingState as? RoomList.LoadingState.Loaded)?.numberOfRooms == 0 -> InboxContent.Empty
            loadingState == RoomList.LoadingState.NotLoaded -> InboxContent.Loading
            else -> rows?.let { InboxContent.Rows(it) } ?: InboxContent.Loading
        }

        fun handleEvent(event: InboxEvent) {
            when (event) {
                is InboxEvent.UpdateVisibleRange -> coroutineScope.launch {
                    dataSource.updateVisibleRange(event.range)
                }
                InboxEvent.SelectAllChip -> selection = InboxChipSelection()
                InboxEvent.ToggleUnreadChip -> selection = selection.copy(unread = !selection.unread)
                is InboxEvent.SelectNetworkChip -> selection = selection.copy(
                    networkId = event.networkId.takeIf { it != selection.networkId },
                )
                is InboxEvent.ShowRowMenu -> menuRoomId = event.roomId
                InboxEvent.HideRowMenu -> menuRoomId = null
                is InboxEvent.SetNetworkTag -> {
                    menuRoomId = null
                    coroutineScope.launch {
                        val tag = event.tag
                        if (tag == null) roomOrigins.detectAgain(event.roomId) else roomOrigins.setManual(event.roomId, tag)
                    }
                }
                is InboxEvent.DetectAgain -> {
                    menuRoomId = null
                    coroutineScope.launch {
                        roomOrigins.detectAgain(event.roomId)
                    }
                }
                is InboxEvent.DismissBanner -> {
                    when (event.banner) {
                        InboxBanner.OFFLINE -> Unit
                        InboxBanner.CONFIRM_RECOVERY_KEY,
                        InboxBanner.SET_UP_RECOVERY -> {
                            securityBannerDismissed = true
                        }
                        InboxBanner.FULL_SCREEN_INTENT -> fullScreenIntentPermissionsState.eventSink(FullScreenIntentPermissionsEvent.Dismiss)
                        InboxBanner.BATTERY_OPTIMIZATION -> batteryOptimizationState.eventSink(BatteryOptimizationEvent.Dismiss)
                        InboxBanner.PUSH_NOT_SET_UP,
                        InboxBanner.PUSH_NOTIFICATIONS_OFF,
                        InboxBanner.PUSH_DISTRIBUTOR_GONE -> pushBannerDismissed = true
                    }
                }
                is InboxEvent.BannerAction -> when (event.banner) {
                    InboxBanner.FULL_SCREEN_INTENT -> fullScreenIntentPermissionsState.eventSink(FullScreenIntentPermissionsEvent.OpenSettings)
                    InboxBanner.BATTERY_OPTIMIZATION -> batteryOptimizationState.eventSink(BatteryOptimizationEvent.RequestDisableOptimizations)
                    // The recovery banners navigate from the view; the offline banner has no button.
                    InboxBanner.OFFLINE,
                    InboxBanner.CONFIRM_RECOVERY_KEY,
                    InboxBanner.SET_UP_RECOVERY,
                    // M14: the push banners open the setup screen from the view.
                    InboxBanner.PUSH_NOT_SET_UP,
                    InboxBanner.PUSH_NOTIFICATIONS_OFF,
                    InboxBanner.PUSH_DISTRIBUTOR_GONE -> Unit
                }
                is InboxEvent.MarkAsRead -> {
                    menuRoomId = null
                    runAction("mark as read", event.roomId) { roomActions.markAsRead(event.roomId) }
                }
                is InboxEvent.MarkAsUnread -> {
                    menuRoomId = null
                    runAction("mark as unread", event.roomId) { roomActions.markAsUnread(event.roomId) }
                }
                // The favourite item is a switch, as in Element: the sheet stays open and the switch follows the room.
                is InboxEvent.SetFavourite -> runAction("favourite", event.roomId) {
                    roomActions.setFavourite(event.roomId, event.isFavourite)
                }
                is InboxEvent.SetMuted -> {
                    menuRoomId = null
                    runAction("mute", event.roomId) {
                        if (event.isMuted) roomActions.mute(event.roomId) else roomActions.unmute(event.roomId)
                    }
                }
                is InboxEvent.LeaveRoom -> {
                    menuRoomId = null
                    leaveRoomState.eventSink(LeaveRoomEvent.LeaveRoom(event.roomId, needsConfirmation = event.needsConfirmation))
                }
            }
        }

        return InboxState(
            currentUser = currentUser,
            showAvatarIndicator = showAvatarIndicator,
            content = content,
            snackbarMessage = snackbarMessage,
            chips = chips,
            rowMenu = rowMenu,
            banner = banner,
            requests = requests,
            favourites = favourites,
            search = searchState,
            leaveRoomState = leaveRoomState,
            eventSink = ::handleEvent,
        )
    }

    private suspend fun applyFilters(selection: InboxChipSelection, networkRooms: Set<RoomId>) {
        dataSource.updateFilter(InboxFilters.mainListFilter(selection, networkRooms))
        favouritesDataSource.updateFilter(InboxFilters.favouritesFilter(selection, networkRooms))
    }
}
