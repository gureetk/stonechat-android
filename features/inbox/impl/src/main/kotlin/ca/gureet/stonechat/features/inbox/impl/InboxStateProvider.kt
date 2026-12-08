/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import ca.gureet.stonechat.features.inbox.impl.model.InboxBanner
import ca.gureet.stonechat.features.inbox.impl.model.InboxChip
import ca.gureet.stonechat.features.inbox.impl.model.InboxChipSelection
import ca.gureet.stonechat.features.inbox.impl.model.InboxChips
import ca.gureet.stonechat.features.inbox.impl.model.InboxNetwork
import ca.gureet.stonechat.features.inbox.impl.model.InboxPreview
import ca.gureet.stonechat.features.inbox.impl.model.InboxRow
import ca.gureet.stonechat.features.inbox.impl.model.InboxRowKind
import ca.gureet.stonechat.features.inbox.impl.model.InboxUnread
import ca.gureet.stonechat.features.inbox.impl.search.InboxSearchState
import ca.gureet.stonechat.features.inbox.impl.search.anInboxSearchState
import ca.gureet.stonechat.features.networks.api.ManualTag
import ca.gureet.stonechat.features.networks.api.OriginSource
import io.element.android.features.invite.api.InviteData
import io.element.android.features.leaveroom.api.LeaveRoomEvent
import io.element.android.features.leaveroom.api.LeaveRoomState
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.ui.model.InviteSender
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

/**
 * Preview states: 0 loading, 1 empty, 2 and 3 the row kinds of M5 (split in two so each fits a phone screen),
 * 4 the first rows with the attention dot on the avatar button.
 * M7: 5 badges (icon, letter, none, long network name; unread, muted and sending with badges), 6 Unread selected,
 * 7 a network selected, 8 Unread and a network, 9 six networks overflowing the chip row, 10 a filter with no chats,
 * 11 the long-press sheet.
 * M8a: 12 the whole header (offline banner, Requests with the unseen dot, eight favourites, chips, then rows) on the
 * 1080 by 1920 screen, so the rows left above the fold can be counted; 13 Requests (seen) and four favourites;
 * 14 the skeleton under the offline banner.
 */
class InboxStateProvider : PreviewParameterProvider<InboxState> {
    override val values: Sequence<InboxState>
        get() = sequenceOf(
            anInboxState(content = InboxContent.Loading),
            anInboxState(content = InboxContent.Empty),
            anInboxState(content = InboxContent.Rows(previewRowsCommon().toImmutableList())),
            anInboxState(content = InboxContent.Rows(previewRowsRare().toImmutableList())),
            anInboxState(content = InboxContent.Rows(previewRowsCommon().toImmutableList()), showAvatarIndicator = true),
            anInboxState(content = InboxContent.Rows(previewRowsBadges().toImmutableList()), chips = previewChips()),
            anInboxState(
                content = InboxContent.Rows(previewRowsBadges().filter { it.unread != InboxUnread.NONE }.toImmutableList()),
                chips = previewChips(InboxChipSelection(unread = true)),
            ),
            anInboxState(
                content = InboxContent.Rows(previewRowsBadges().filter { it.network?.networkId == "whatsapp" }.toImmutableList()),
                chips = previewChips(InboxChipSelection(networkId = "whatsapp")),
            ),
            anInboxState(
                content = InboxContent.Rows(
                    previewRowsBadges().filter { it.network?.networkId == "whatsapp" && it.unread != InboxUnread.NONE }.toImmutableList()
                ),
                chips = previewChips(InboxChipSelection(unread = true, networkId = "whatsapp")),
            ),
            anInboxState(
                content = InboxContent.Rows(previewRowsBadges().toImmutableList()),
                chips = previewChips(networks = previewSixNetworks()),
            ),
            anInboxState(
                content = InboxContent.Rows(persistentListOf()),
                chips = previewChips(InboxChipSelection(unread = true, networkId = "telegram")),
            ),
            anInboxState(
                content = InboxContent.Rows(previewRowsBadges().toImmutableList()),
                chips = previewChips(),
                rowMenu = aPreviewRowMenu(),
            ),
            anInboxState(
                content = InboxContent.Rows(previewRowsBadges().toImmutableList()),
                chips = previewChips(),
                banner = InboxBanner.OFFLINE,
                requests = InboxRequests(count = 2, hasUnseen = true),
                favourites = previewFavourites(8),
            ),
            anInboxState(
                content = InboxContent.Rows(previewRowsCommon().toImmutableList()),
                chips = previewChips(),
                requests = InboxRequests(count = 1, hasUnseen = false),
                favourites = previewFavourites(4),
            ),
            anInboxState(content = InboxContent.Loading, banner = InboxBanner.OFFLINE),
        )
}

internal fun anInboxState(
    content: InboxContent = InboxContent.Rows(persistentListOf()),
    showAvatarIndicator: Boolean = false,
    chips: InboxChips = InboxChips(networks = persistentListOf(), selection = InboxChipSelection()),
    rowMenu: InboxRowMenu? = null,
    banner: InboxBanner? = null,
    requests: InboxRequests? = null,
    favourites: ImmutableList<InboxRow> = persistentListOf(),
    search: InboxSearchState = anInboxSearchState(isActive = false),
) = InboxState(
    currentUser = MatrixUser(userId = UserId("@user:example.org"), displayName = "Sam"),
    showAvatarIndicator = showAvatarIndicator,
    content = content,
    snackbarMessage = null,
    chips = chips,
    rowMenu = rowMenu,
    banner = banner,
    requests = requests,
    favourites = favourites,
    search = search,
    leaveRoomState = aPreviewLeaveRoomState(),
    eventSink = {},
)

/** M8b: Element's leave state, which draws nothing until a leave starts. */
internal fun aPreviewLeaveRoomState(): LeaveRoomState = object : LeaveRoomState {
    override val eventSink: (LeaveRoomEvent) -> Unit = {}
}

/**
 * M8a: up to eight favourites: unread ones with the dot (the first, a direct chat, and the sixth), badges (icon and
 * letter), a chat with no badge and a long name that ellipsises.
 */
internal fun previewFavourites(count: Int): ImmutableList<InboxRow> = listOf(
    anInboxRow(
        id = 41,
        name = "Alice",
        isDm = true,
        network = SIGNAL,
        unread = InboxUnread(isHighlighted = true, indicatorCount = 2, isIndicatorAccent = true),
    ),
    anInboxRow(id = 42, name = "Family", network = WHATSAPP),
    anInboxRow(id = 43, name = "Book club"),
    anInboxRow(id = 44, name = "A favourite with a very long name", network = LONG_NAME),
    anInboxRow(id = 45, name = "Bob", isDm = true, network = WHATSAPP),
    anInboxRow(
        id = 46,
        name = "Climbing",
        network = SIGNAL,
        unread = InboxUnread(isHighlighted = true, indicatorCount = null, isIndicatorAccent = true),
    ),
    anInboxRow(id = 47, name = "Work"),
    anInboxRow(id = 48, name = "Neighbourhood", network = WHATSAPP),
).take(count).toImmutableList()

private val WHATSAPP = InboxNetwork(networkId = "whatsapp", name = "WhatsApp", iconMxcUrl = "mxc://example.org/whatsapp")
private val SIGNAL = InboxNetwork(networkId = "signal", name = "Signal", iconMxcUrl = null)
private val LONG_NAME = InboxNetwork(networkId = "longname", name = "A bridge with a long network name", iconMxcUrl = null)

internal fun previewNetworks() = persistentListOf(
    InboxChip(networkId = "whatsapp", name = "WhatsApp"),
    InboxChip(networkId = "signal", name = "Signal"),
    InboxChip(networkId = "telegram", name = "Telegram"),
)

// The long name comes second, so the row visibly runs off the screen's edge.
private fun previewSixNetworks() = persistentListOf(
    InboxChip(networkId = "whatsapp", name = "WhatsApp"),
    InboxChip(networkId = "longname", name = "A bridge with a long network name"),
    InboxChip(networkId = "signal", name = "Signal"),
    InboxChip(networkId = "telegram", name = "Telegram"),
    InboxChip(networkId = "discord", name = "Discord"),
    InboxChip(networkId = "slack", name = "Slack"),
)

internal fun previewChips(
    selection: InboxChipSelection = InboxChipSelection(),
    networks: ImmutableList<InboxChip> = previewNetworks(),
) = InboxChips(networks = networks, selection = selection)

internal fun aPreviewRowMenu(
    network: InboxNetwork? = WHATSAPP,
    source: OriginSource? = OriginSource.BRIDGE_INFO,
    manualTag: ManualTag? = null,
    name: String = "Book club",
    hasNewContent: Boolean = false,
    isFavorite: Boolean = false,
    isMuted: Boolean = false,
    isDm: Boolean = false,
) = InboxRowMenu(
    roomId = RoomId("!room21:example.org"),
    name = name,
    network = network,
    source = source,
    manualTag = manualTag,
    networkChoices = previewNetworks(),
    hasNewContent = hasNewContent,
    isFavorite = isFavorite,
    isMuted = isMuted,
    isDm = isDm,
)

/**
 * M7: an icon badge (the preview draws Element's sample image in place of the bridge's icon), letter badges, a chat
 * with no badge, a long network name, and unread, muted and sending rows with badges.
 */
internal fun previewRowsBadges(): List<InboxRow> = listOf(
    anInboxRow(id = 21, name = "Book club", preview = "Priya: See you on Thursday", time = "9:41 AM", network = WHATSAPP),
    anInboxRow(
        id = 22,
        name = "Alice",
        preview = "Sounds good!",
        time = "9:30 AM",
        isDm = true,
        network = SIGNAL,
        unread = InboxUnread(isHighlighted = true, indicatorCount = 3, isIndicatorAccent = true),
    ),
    anInboxRow(id = 23, name = "Matrix chat", preview = "Lee: A plain Matrix room has no badge", time = "8:12 AM"),
    anInboxRow(id = 24, name = "Long network", preview = "Kim: The badge takes the first letter", time = "8:00 AM", network = LONG_NAME),
    anInboxRow(
        id = 25,
        name = "Neighbourhood",
        preview = "Jo: The market moved to Saturday",
        time = "Yesterday",
        isMuted = true,
        network = WHATSAPP,
        unread = InboxUnread(isHighlighted = false, indicatorCount = 0, isIndicatorAccent = false),
    ),
    anInboxRow(id = 26, name = "Bob", preview = InboxPreview.Sending("On my way"), time = "Mon", isDm = true, network = SIGNAL),
)

/** Read, unread with a count, unread messages only (dot), marked unread, muted with unread messages, a direct chat. */
internal fun previewRowsCommon(): List<InboxRow> = listOf(
    anInboxRow(id = 1, name = "Book club", preview = "Priya: See you on Thursday", time = "9:41 AM"),
    anInboxRow(
        id = 2,
        name = "Family",
        preview = "Dad: Photos from the weekend",
        time = "9:30 AM",
        unread = InboxUnread(isHighlighted = true, indicatorCount = 3, isIndicatorAccent = true),
    ),
    anInboxRow(
        id = 3,
        name = "Climbing",
        preview = "Lee: Anyone free tonight?",
        time = "8:12 AM",
        unread = InboxUnread(isHighlighted = false, indicatorCount = 0, isIndicatorAccent = false),
    ),
    anInboxRow(
        id = 4,
        name = "Project notes",
        preview = "You: Draft is in the shared folder",
        time = "Yesterday",
        unread = InboxUnread(isHighlighted = true, indicatorCount = null, isIndicatorAccent = true),
    ),
    anInboxRow(
        id = 5,
        name = "Neighbourhood",
        preview = "Jo: The market moved to Saturday",
        time = "Yesterday",
        isMuted = true,
        unread = InboxUnread(isHighlighted = false, indicatorCount = 0, isIndicatorAccent = false),
    ),
    anInboxRow(id = 6, name = "Alice", preview = "Sounds good!", time = "Mon", isDm = true),
)

/** A very long name and preview, a message being sent, one that failed. M8a: the two invites moved to the Requests screen. */
internal fun previewRowsRare(): List<InboxRow> = listOf(
    anInboxRow(
        id = 7,
        name = "A chat with a very long name that does not fit on one line of the inbox",
        preview = "Morgan: A very long message that goes on and on and certainly does not fit on one line either",
        time = "12 Nov",
    ),
    anInboxRow(id = 8, name = "Bob", preview = InboxPreview.Sending("On my way"), time = "9:42 AM", isDm = true),
    anInboxRow(id = 9, name = "Weekend trip", preview = InboxPreview.Failed, time = "9:40 AM"),
)

internal fun anInboxRow(
    id: Int,
    name: String?,
    preview: String = "",
    time: String = "",
    kind: InboxRowKind = InboxRowKind.CHAT,
    isDm: Boolean = false,
    isMuted: Boolean = false,
    unread: InboxUnread = InboxUnread.NONE,
    inviter: String? = null,
    network: InboxNetwork? = null,
) = anInboxRow(
    id = id,
    name = name,
    preview = if (preview.isEmpty()) InboxPreview.None else InboxPreview.Synced(preview),
    time = time,
    kind = kind,
    isDm = isDm,
    isMuted = isMuted,
    unread = unread,
    inviter = inviter,
    network = network,
)

internal fun anInboxRow(
    id: Int,
    name: String?,
    preview: InboxPreview,
    time: String = "",
    kind: InboxRowKind = InboxRowKind.CHAT,
    isDm: Boolean = false,
    isMuted: Boolean = false,
    unread: InboxUnread = InboxUnread.NONE,
    inviter: String? = null,
    network: InboxNetwork? = null,
): InboxRow {
    val roomId = RoomId("!room$id:example.org")
    val inviterId = inviter?.let { UserId("@" + it.lowercase() + ":example.org") }
    return InboxRow(
        roomId = roomId,
        kind = kind,
        name = name,
        avatarData = AvatarData(id = roomId.value, name = name, size = AvatarSize.RoomListItem),
        heroes = persistentListOf(),
        isSpace = false,
        isTombstoned = false,
        isDm = isDm,
        time = time,
        preview = preview,
        unread = unread,
        isMuted = isMuted,
        inviteSender = inviterId?.let {
            InviteSender(
                userId = it,
                displayName = inviter,
                avatarData = AvatarData(id = it.value, name = inviter, size = AvatarSize.InviteSender),
                membershipChangeReason = null,
            )
        },
        inviteData = if (kind == InboxRowKind.INVITE) InviteData(roomId = roomId, roomName = name ?: roomId.value, isDm = isDm) else null,
        network = network,
        // M8b: an unread row has new content (the sheet and the swipe then offer "Mark as read").
        hasNewContent = kind == InboxRowKind.CHAT && (unread.isHighlighted || unread.indicatorCount != null),
    )
}
