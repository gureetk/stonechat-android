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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import ca.gureet.stonechat.features.inbox.impl.datasource.InboxDataSource
import ca.gureet.stonechat.features.inbox.impl.model.InboxRow
import dev.zacsweers.metro.Inject
import io.element.android.features.invite.api.acceptdecline.AcceptDeclineInviteEvent
import io.element.android.features.invite.api.acceptdecline.AcceptDeclineInviteState
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarDispatcher
import io.element.android.libraries.designsystem.utils.snackbar.collectSnackbarMessageAsState
import io.element.android.libraries.indicator.api.IndicatorService
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.roomlist.RoomList
import io.element.android.libraries.matrix.ui.safety.rememberHideInvitesAvatar
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.launch

@Inject
class InboxPresenter(
    private val client: MatrixClient,
    private val dataSource: InboxDataSource,
    private val indicatorService: IndicatorService,
    private val acceptDeclineInvitePresenter: Presenter<AcceptDeclineInviteState>,
    private val snackbarDispatcher: SnackbarDispatcher,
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

        // The same order as Element's room list: an empty loaded list wins, then the skeleton until rows arrive.
        val content = when {
            (loadingState as? RoomList.LoadingState.Loaded)?.numberOfRooms == 0 -> InboxContent.Empty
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
            }
        }

        return InboxState(
            currentUser = currentUser,
            showAvatarIndicator = showAvatarIndicator,
            content = content,
            hideInviteAvatars = hideInviteAvatars,
            acceptDeclineInviteState = acceptDeclineInviteState,
            snackbarMessage = snackbarMessage,
            eventSink = ::handleEvent,
        )
    }
}
