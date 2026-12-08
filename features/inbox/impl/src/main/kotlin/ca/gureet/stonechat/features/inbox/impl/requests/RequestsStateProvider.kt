/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.requests

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import ca.gureet.stonechat.features.inbox.impl.anInboxRow
import ca.gureet.stonechat.features.inbox.impl.model.InboxRow
import ca.gureet.stonechat.features.inbox.impl.model.InboxRowKind
import io.element.android.features.invite.api.acceptdecline.anAcceptDeclineInviteState
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** 0: three invites (a direct chat, a group, a space), 1: the last one gone ("No requests"), 2: loading. */
class RequestsStateProvider : PreviewParameterProvider<RequestsState> {
    override val values: Sequence<RequestsState>
        get() = sequenceOf(
            aRequestsState(rows = previewInvites()),
            aRequestsState(rows = persistentListOf()),
            aRequestsState(rows = null),
        )
}

internal fun aRequestsState(rows: ImmutableList<InboxRow>?) = RequestsState(
    rows = rows,
    hideInviteAvatars = false,
    acceptDeclineInviteState = anAcceptDeclineInviteState(),
    eventSink = {},
)

internal fun previewInvites(): ImmutableList<InboxRow> = persistentListOf(
    anInboxRow(id = 31, name = "Charlie", kind = InboxRowKind.INVITE, isDm = true, inviter = "Charlie"),
    anInboxRow(id = 32, name = "Running group", kind = InboxRowKind.INVITE, inviter = "Dana"),
    anInboxRow(id = 33, name = "Neighbourhood space", kind = InboxRowKind.INVITE, inviter = "Jo"),
)
