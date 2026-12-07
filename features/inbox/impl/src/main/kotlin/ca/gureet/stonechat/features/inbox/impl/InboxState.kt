/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl

import androidx.compose.runtime.Immutable
import ca.gureet.stonechat.features.inbox.impl.model.InboxRow
import io.element.android.features.invite.api.acceptdecline.AcceptDeclineInviteState
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarMessage
import io.element.android.libraries.matrix.api.user.MatrixUser
import kotlinx.collections.immutable.ImmutableList

data class InboxState(
    val currentUser: MatrixUser,
    /** A red dot on the avatar button: something in Settings needs attention (Element's `IndicatorService`). */
    val showAvatarIndicator: Boolean,
    val content: InboxContent,
    /** Element's media preview setting can hide the avatars of invites. */
    val hideInviteAvatars: Boolean,
    val acceptDeclineInviteState: AcceptDeclineInviteState,
    val snackbarMessage: SnackbarMessage?,
    val eventSink: (InboxEvent) -> Unit,
)

@Immutable
sealed interface InboxContent {
    /** Until the first page arrives: placeholder rows. */
    data object Loading : InboxContent

    /** The room list loaded with no rooms at all. */
    data object Empty : InboxContent

    data class Rows(val rows: ImmutableList<InboxRow>) : InboxContent
}
