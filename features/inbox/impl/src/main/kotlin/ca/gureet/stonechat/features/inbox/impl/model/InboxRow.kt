/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.model

import androidx.compose.runtime.Immutable
import io.element.android.features.invite.api.InviteData
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.ui.model.InviteSender
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** Everything one row of the inbox draws. Built by [ca.gureet.stonechat.features.inbox.impl.datasource.InboxRowFactory]. */
@Immutable
data class InboxRow(
    val roomId: RoomId,
    val kind: InboxRowKind,
    /** The room's display name, or null when it has none (the row then says so in italics). */
    val name: String?,
    val avatarData: AvatarData,
    val heroes: ImmutableList<AvatarData>,
    val isSpace: Boolean,
    val isTombstoned: Boolean,
    val isDm: Boolean,
    /** Time or date of the latest event, empty when there is none. */
    val time: String,
    val preview: InboxPreview,
    val unread: InboxUnread,
    val isMuted: Boolean,
    /** Who sent the invite. Only for [InboxRowKind.INVITE]. */
    val inviteSender: InviteSender?,
    /** What the shared accept and decline flow needs. Only for [InboxRowKind.INVITE]. */
    val inviteData: InviteData?,
    // M7: what the hide rules need (InboxHideRules), copied from RoomInfo by the factory.
    /** The room is direct (`m.direct`, or an invite marked `is_direct`). */
    val isDirect: Boolean = false,
    /** The room's own `m.room.name`, or null when it has none ([name] is then computed). */
    val rawName: String? = null,
    /** The other member of a direct chat, as Element gives heroes: only for a DM with one other member, else empty. */
    val heroUserIds: ImmutableList<UserId> = persistentListOf(),
    /** M7: the network badge, set after the row cache from RoomOrigins. Null for a plain Matrix chat and for invites. */
    val network: InboxNetwork? = null,
    /** M8a: the room has the `m.favourite` tag. The favourites list checks it too, in case a page arrives before its filter. */
    val isFavorite: Boolean = false,
    /** M8b: Element's `hasNewContent`: the sheet offers "Mark as read" when true, "Mark as unread" when false, and so does the swipe. */
    val hasNewContent: Boolean = false,
)

/** M7: the network a row belongs to, as its badge shows it. */
@Immutable
data class InboxNetwork(
    val networkId: String,
    val name: String,
    /** The bridge's icon (`mxc://`), or null: the badge then shows the name's first letter. */
    val iconMxcUrl: String?,
)

enum class InboxRowKind {
    /** A joined chat: tapping opens it. */
    CHAT,

    /** An invite: Accept and Decline, not tappable as a chat. */
    INVITE,

    /** A room the user asked to join. Tapping opens Element's join screen, as in Element's list. */
    KNOCKED,
}

/** The latest event as Element's room list shows it (`LatestEvent` in features/home). */
@Immutable
sealed interface InboxPreview {
    data object None : InboxPreview

    data class Synced(val text: CharSequence?) : InboxPreview

    data class Sending(val text: CharSequence?) : InboxPreview

    data object Failed : InboxPreview
}

/**
 * Unread state, decided by Element's rules (see [ca.gureet.stonechat.features.inbox.impl.datasource.InboxUnreadRules]).
 *
 * @property isHighlighted the time is in the accent colour and the preview is bright.
 * @property indicatorCount null: no indicator; 0: a dot; more: a count badge.
 * @property isIndicatorAccent the indicator is in the accent colour, else in a quiet grey.
 */
@Immutable
data class InboxUnread(
    val isHighlighted: Boolean,
    val indicatorCount: Long?,
    val isIndicatorAccent: Boolean,
) {
    companion object {
        val NONE = InboxUnread(isHighlighted = false, indicatorCount = null, isIndicatorAccent = false)
    }
}
