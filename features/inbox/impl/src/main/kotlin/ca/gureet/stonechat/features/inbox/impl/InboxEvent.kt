/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl

import ca.gureet.stonechat.features.inbox.impl.model.InboxBanner
import ca.gureet.stonechat.features.networks.api.ManualTag
import io.element.android.libraries.matrix.api.core.RoomId

sealed interface InboxEvent {
    /** The visible rows, as row indices (the view has already subtracted the header items). */
    data class UpdateVisibleRange(val range: IntRange) : InboxEvent

    // M7: the chips.
    data object SelectAllChip : InboxEvent
    data object ToggleUnreadChip : InboxEvent

    /** Selects a network, or clears it when it is the selected one. */
    data class SelectNetworkChip(val networkId: String) : InboxEvent

    // M7: the long-press sheet of a row.
    data class ShowRowMenu(val roomId: RoomId) : InboxEvent
    data object HideRowMenu : InboxEvent

    /** The user's network for a room; null is "Automatic" (clears the tag and asks again). */
    data class SetNetworkTag(val roomId: RoomId, val tag: ManualTag?) : InboxEvent
    data class DetectAgain(val roomId: RoomId) : InboxEvent

    // M8a: the banner. The recovery banners' buttons navigate (the view calls the node's callbacks); the permission
    // banners' buttons are these events. A security banner's dismissal lasts until the app restarts, as in Element.
    data class DismissBanner(val banner: InboxBanner) : InboxEvent
    data class BannerAction(val banner: InboxBanner) : InboxEvent

    // M8b: the sheet's actions (and the swipe's, which is MarkAsRead or MarkAsUnread). Each one but the favourite switch
    // closes the sheet first, as in Element; a failure shows a snackbar.
    data class MarkAsRead(val roomId: RoomId) : InboxEvent
    data class MarkAsUnread(val roomId: RoomId) : InboxEvent
    data class SetFavourite(val roomId: RoomId, val isFavourite: Boolean) : InboxEvent
    data class SetMuted(val roomId: RoomId, val isMuted: Boolean) : InboxEvent

    /** Element's leave flow. [needsConfirmation] is false only after the user picked new owners to leave a room they own. */
    data class LeaveRoom(val roomId: RoomId, val needsConfirmation: Boolean = true) : InboxEvent
}
