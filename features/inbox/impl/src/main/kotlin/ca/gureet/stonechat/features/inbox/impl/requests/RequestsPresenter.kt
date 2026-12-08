/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.requests

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import ca.gureet.stonechat.features.inbox.impl.datasource.InboxRequestsDataSource
import ca.gureet.stonechat.features.inbox.impl.model.InboxRow
import dev.zacsweers.metro.Inject
import io.element.android.features.invite.api.SeenInvitesStore
import io.element.android.features.invite.api.acceptdecline.AcceptDeclineInviteEvent
import io.element.android.features.invite.api.acceptdecline.AcceptDeclineInviteState
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.ui.safety.rememberHideInvitesAvatar
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.first

/**
 * M8a: the Requests screen. Its rows come from [InboxRequestsDataSource], which the inbox presenter keeps running.
 * Every invite shown is marked seen (Element's [SeenInvitesStore]), which clears the Requests row's dot. Accept and
 * decline go to Element's shared invite presenter, as M5's invite rows did; decline asks first and offers no block.
 */
@Inject
class RequestsPresenter(
    private val client: MatrixClient,
    private val requestsDataSource: InboxRequestsDataSource,
    private val seenInvitesStore: SeenInvitesStore,
    private val acceptDeclineInvitePresenter: Presenter<AcceptDeclineInviteState>,
) : Presenter<RequestsState> {
    @Composable
    override fun present(): RequestsState {
        val acceptDeclineInviteState = acceptDeclineInvitePresenter.present()
        val hideInviteAvatars by client.rememberHideInvitesAvatar()
        val rows by produceState<ImmutableList<InboxRow>?>(initialValue = null) {
            requestsDataSource.rows.collect { value = it }
        }
        LaunchedEffect(rows) {
            val shown = rows ?: return@LaunchedEffect
            val seen = seenInvitesStore.seenRoomIds().first()
            shown.filter { it.roomId !in seen }.forEach { seenInvitesStore.markAsSeen(it.roomId) }
        }

        fun handleEvent(event: RequestsEvent) {
            when (event) {
                is RequestsEvent.AcceptInvite -> acceptDeclineInviteState.eventSink(
                    AcceptDeclineInviteEvent.AcceptInvite(event.inviteData)
                )
                // The shared invite view asks for confirmation itself. Blocking the sender is not offered here.
                is RequestsEvent.DeclineInvite -> acceptDeclineInviteState.eventSink(
                    AcceptDeclineInviteEvent.DeclineInvite(event.inviteData, blockUser = false, shouldConfirm = true)
                )
            }
        }

        return RequestsState(
            rows = rows,
            hideInviteAvatars = hideInviteAvatars,
            acceptDeclineInviteState = acceptDeclineInviteState,
            eventSink = ::handleEvent,
        )
    }
}
