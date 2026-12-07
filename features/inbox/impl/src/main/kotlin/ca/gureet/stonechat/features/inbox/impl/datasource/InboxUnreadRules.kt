/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.datasource

import ca.gureet.stonechat.features.inbox.impl.model.InboxUnread
import io.element.android.libraries.matrix.api.room.RoomInfo
import io.element.android.libraries.matrix.api.room.RoomNotificationMode

/**
 * Element's unread rules, copied so the inbox decides exactly as Element's room list does. Only the look differs.
 *
 * Sources (Element X v26.11.1, features/home/impl):
 * - `RoomListRoomSummary.isHighlighted` and `hasNewContent` (model/RoomListRoomSummary.kt).
 * - `unreadIndicatorCount(showUnreadCount, showAllActivity)` and the indicator tint in `MessagePreviewAndIndicatorRow`
 *   (components/RoomSummaryRow.kt).
 *
 * Element reads `showUnreadCount` and `showAllActivity` from two feature flags (`FeatureFlags.UnreadIndicatorCount`
 * and `ShowAllActivityInRoomListFeature`). Both default to true and Stonechat has no way to change them, so they are
 * fixed to true here.
 */
internal object InboxUnreadRules {
    private const val SHOW_UNREAD_COUNT = true
    private const val SHOW_ALL_ACTIVITY = true

    fun isMuted(info: RoomInfo): Boolean = info.userDefinedNotificationMode == RoomNotificationMode.MUTE

    /** Element: `isHighlighted`. The time takes the accent colour. */
    fun isHighlighted(info: RoomInfo): Boolean {
        return !isMuted(info) && (info.numUnreadNotifications > 0 || info.numUnreadMentions > 0) ||
            info.isMarkedUnread
    }

    /** Element: `hasNewContent`. Element draws the indicator only when this is true. */
    fun hasNewContent(info: RoomInfo): Boolean {
        return info.numUnreadMessages > 0 ||
            info.numUnreadMentions > 0 ||
            info.numUnreadNotifications > 0 ||
            info.isMarkedUnread
    }

    /**
     * Element: `unreadIndicatorCount`. null shows nothing, 0 a dot, more a count.
     * A chat that is only marked unread gets null here, as in Element: it shows as highlighted, with no dot.
     */
    fun indicatorCount(info: RoomInfo): Long? {
        return when {
            !isMuted(info) && info.numUnreadNotifications > 0 -> if (SHOW_UNREAD_COUNT) info.numUnreadNotifications else 0
            SHOW_ALL_ACTIVITY -> if (info.numUnreadMessages > 0) 0 else null
            else -> null
        }
    }

    fun unread(info: RoomInfo): InboxUnread {
        val highlighted = isHighlighted(info)
        return InboxUnread(
            isHighlighted = highlighted,
            indicatorCount = indicatorCount(info).takeIf { hasNewContent(info) },
            isIndicatorAccent = highlighted,
        )
    }
}
