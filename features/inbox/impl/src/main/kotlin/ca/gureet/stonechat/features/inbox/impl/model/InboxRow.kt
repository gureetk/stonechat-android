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
import io.element.android.libraries.matrix.ui.model.InviteSender
import kotlinx.collections.immutable.ImmutableList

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
