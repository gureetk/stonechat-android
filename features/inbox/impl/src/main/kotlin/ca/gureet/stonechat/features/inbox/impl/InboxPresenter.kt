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
import androidx.compose.runtime.setValue
import ca.gureet.stonechat.features.inbox.impl.datasource.InboxDataSource
import ca.gureet.stonechat.features.inbox.impl.datasource.toInboxNetwork
import ca.gureet.stonechat.features.inbox.impl.model.InboxChip
import ca.gureet.stonechat.features.inbox.impl.model.InboxChipSelection
import ca.gureet.stonechat.features.inbox.impl.model.InboxChips
import ca.gureet.stonechat.features.inbox.impl.model.InboxFilters
import ca.gureet.stonechat.features.inbox.impl.model.InboxRow
import ca.gureet.stonechat.features.networks.api.RoomOrigins
import dev.zacsweers.metro.Inject
import io.element.android.features.invite.api.acceptdecline.AcceptDeclineInviteEvent
import io.element.android.features.invite.api.acceptdecline.AcceptDeclineInviteState
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.designsystem.utils.snackbar.collectSnackbarMessageAsState
import io.element.android.libraries.indicator.api.IndicatorService
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.roomlist.RoomList
import io.element.android.libraries.matrix.ui.safety.rememberHideInvitesAvatar
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/** M7: a network chip's filter is applied again at most this often while its rooms are being found. */
internal const val FILTER_REAPPLY_INTERVAL_MS = 1_000L

@Inject
class InboxPresenter(
    private val client: MatrixClient,
    private val dataSource: InboxDataSource,
    private val indicatorService: IndicatorService,
    private val acceptDeclineInvitePresenter: Presenter<AcceptDeclineInviteState>,
    private val snackbarDispatcher: SnackbarDispatcher,
    private val roomOrigins: RoomOrigins,
) : Presenter<InboxState> {
    @Composable
    override fun present(): InboxState {
        val coroutineScope = rememberCoroutineScope()
        val acceptDeclineInviteState = acceptDeclineInvitePresenter.present()

        LaunchedEffect(Unit) {
            dataSource.launchIn(this)
        }
        LaunchedEffect(Unit) {
            // Refresh the profile, as Element's home does.
            client.getUserProfile()
        }

        val currentUser by client.userProfile.collectAsState()
        val showAvatarIndicator by indicatorService.showRoomListTopBarIndicator()
        val hideInviteAvatars by client.rememberHideInvitesAvatar()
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
        // Until a chip is first used, the list keeps the filter it was made with (M5's list, untouched).
        val hasFiltered = remember { AtomicBoolean(false) }
        LaunchedEffect(selection) {
            if (selection.isAll && !hasFiltered.get()) return@LaunchedEffect
            hasFiltered.set(true)
            val networkId = selection.networkId
            if (networkId == null) {
                dataSource.updateFilter(InboxFilters.roomListFilter(selection, emptySet()))
                return@LaunchedEffect
            }
            // The network's rooms grow while the tree is walked and rooms resolve: apply the filter again, at most once a second.
            roomOrigins.badges
                .map { roomOrigins.roomsOf(networkId) }
                .distinctUntilChanged()
                .conflate()
                .collect { rooms ->
                    dataSource.updateFilter(InboxFilters.roomListFilter(selection, rooms))
                    delay(FILTER_REAPPLY_INTERVAL_MS)
                }
        }
        val chips = InboxChips(
            networks = networks.map { InboxChip(networkId = it.networkId, name = it.name) }.toImmutableList(),
            selection = selection,
        )

        // M7: the long-press sheet.
        var menuRoomId by remember { mutableStateOf<RoomId?>(null) }
        val rowMenu = menuRoomId?.let { roomId ->
            InboxRowMenu(
                roomId = roomId,
                name = rows?.firstOrNull { it.roomId == roomId }?.name,
                network = badges[roomId]?.toInboxNetwork(),
                source = roomOrigins.sourceOf(roomId),
                manualTag = roomOrigins.manualTagOf(roomId),
                networkChoices = chips.networks,
            )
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
                is InboxEvent.AcceptInvite -> acceptDeclineInviteState.eventSink(
                    AcceptDeclineInviteEvent.AcceptInvite(event.inviteData)
                )
                // The shared invite view asks for confirmation itself. Blocking the sender is not offered here.
                is InboxEvent.DeclineInvite -> acceptDeclineInviteState.eventSink(
                    AcceptDeclineInviteEvent.DeclineInvite(event.inviteData, blockUser = false, shouldConfirm = true)
                )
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
            }
        }

        return InboxState(
            currentUser = currentUser,
            showAvatarIndicator = showAvatarIndicator,
            content = content,
            hideInviteAvatars = hideInviteAvatars,
            acceptDeclineInviteState = acceptDeclineInviteState,
            snackbarMessage = snackbarMessage,
            chips = chips,
            rowMenu = rowMenu,
            eventSink = ::handleEvent,
        )
    }
}
