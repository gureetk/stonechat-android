/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl

import androidx.compose.runtime.Immutable
import ca.gureet.stonechat.features.inbox.impl.model.InboxBanner
import ca.gureet.stonechat.features.inbox.impl.model.InboxChip
import ca.gureet.stonechat.features.inbox.impl.model.InboxChips
import ca.gureet.stonechat.features.inbox.impl.model.InboxHeader
import ca.gureet.stonechat.features.inbox.impl.model.InboxHeaderItem
import ca.gureet.stonechat.features.inbox.impl.model.InboxNetwork
import ca.gureet.stonechat.features.inbox.impl.model.InboxRow
import ca.gureet.stonechat.features.networks.api.ManualTag
import ca.gureet.stonechat.features.networks.api.OriginSource
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarMessage
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.user.MatrixUser
import kotlinx.collections.immutable.ImmutableList

data class InboxState(
    val currentUser: MatrixUser,
    /** A red dot on the avatar button: something in Settings needs attention (Element's `IndicatorService`). */
    val showAvatarIndicator: Boolean,
    val content: InboxContent,
    val snackbarMessage: SnackbarMessage?,
    /** M7: the chip row above the list. */
    val chips: InboxChips,
    /** M7: the long-press sheet, when open. */
    val rowMenu: InboxRowMenu?,
    /** M8a: the one banner at the top of the list, or none. */
    val banner: InboxBanner?,
    /** M8a: the Requests row, shown only while there are invites. */
    val requests: InboxRequests?,
    /** M8a: the favourites grid, at most eight, after the chips' filter. Empty hides the grid. */
    val favourites: ImmutableList<InboxRow>,
    val eventSink: (InboxEvent) -> Unit,
) {
    /** M8a: the list's header items present now, in order. The view counts these, never a constant. */
    val headerItems: List<InboxHeaderItem>
        get() = InboxHeader.items(hasBanner = banner != null, hasRequests = requests != null, hasFavourites = favourites.isNotEmpty())
}

/** M8a: the Requests row: how many invites, and whether any is unseen (Element's `SeenInvitesStore`). */
@Immutable
data class InboxRequests(
    val count: Int,
    val hasUnseen: Boolean,
)

/** M7: the long-press sheet of a row. One item for now (Network); M8b adds the others. */
@Immutable
data class InboxRowMenu(
    val roomId: RoomId,
    /** The chat's name, or null when it has none. */
    val name: String?,
    /** The badge the row shows now, or null. */
    val network: InboxNetwork?,
    /** Where that badge came from. */
    val source: OriginSource?,
    /** The user's own tag: a network, "none", or null for automatic. */
    val manualTag: ManualTag?,
    /** The networks to choose from. */
    val networkChoices: ImmutableList<InboxChip>,
) {
    /** "Detect again" shows for a room with a detected or tagged badge, or a "none" tag. */
    val canDetectAgain: Boolean get() = network != null || manualTag != null
}

@Immutable
sealed interface InboxContent {
    /** Until the first page arrives: placeholder rows. */
    data object Loading : InboxContent

    /** The room list loaded with no rooms at all. */
    data object Empty : InboxContent

    data class Rows(val rows: ImmutableList<InboxRow>) : InboxContent
}
