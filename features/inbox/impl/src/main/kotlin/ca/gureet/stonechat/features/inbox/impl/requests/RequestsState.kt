/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.requests

import ca.gureet.stonechat.features.inbox.impl.model.InboxRow
import io.element.android.features.invite.api.InviteData
import io.element.android.features.invite.api.acceptdecline.AcceptDeclineInviteState
import kotlinx.collections.immutable.ImmutableList

/** M8a: the Requests screen. */
data class RequestsState(
    /** The invites, most recent first; null until the first list arrives. */
    val rows: ImmutableList<InboxRow>?,
    /** Element's media preview setting can hide the avatars of invites. */
    val hideInviteAvatars: Boolean,
    val acceptDeclineInviteState: AcceptDeclineInviteState,
    val eventSink: (RequestsEvent) -> Unit,
)

sealed interface RequestsEvent {
    data class AcceptInvite(val inviteData: InviteData) : RequestsEvent
    data class DeclineInvite(val inviteData: InviteData) : RequestsEvent
}
