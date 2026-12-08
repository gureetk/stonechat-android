/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.actions

import ca.gureet.stonechat.features.inbox.impl.InboxEvent
import ca.gureet.stonechat.features.inbox.impl.model.InboxRow

/**
 * M8b: the swipe on a chat row sends the same event as the sheet's read item: "Mark as read" when the chat has new
 * content (Element's `hasNewContent`), else "Mark as unread".
 */
internal object InboxSwipe {
    fun eventFor(row: InboxRow): InboxEvent = if (row.hasNewContent) {
        InboxEvent.MarkAsRead(row.roomId)
    } else {
        InboxEvent.MarkAsUnread(row.roomId)
    }
}
