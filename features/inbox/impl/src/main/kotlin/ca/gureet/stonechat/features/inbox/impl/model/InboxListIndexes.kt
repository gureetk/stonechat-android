/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.model

/**
 * Items of the inbox list that come before the first row: the chips (M7). M8 adds the banner, the Requests row and the
 * favourites grid before the chips and raises this count.
 */
const val INBOX_HEADER_ITEM_COUNT = 1

object InboxListIndexes {
    /**
     * The rows' own index range from the list's visible item indexes. Header items (the pinned chips stay visible at
     * index 0) are left out, and so is anything after the [rowCount] rows (the filter-empty line, which shows only when
     * there are no rows). Empty when no row is visible.
     */
    fun rowRange(visibleItemIndexes: List<Int>, rowCount: Int, headerItemCount: Int = INBOX_HEADER_ITEM_COUNT): IntRange {
        val rowIndexes = visibleItemIndexes.filter { it >= headerItemCount && it - headerItemCount < rowCount }
        val first = rowIndexes.minOrNull() ?: return IntRange.EMPTY
        val last = rowIndexes.max()
        return (first - headerItemCount)..(last - headerItemCount)
    }
}
