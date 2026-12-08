/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.model

/**
 * The items of the inbox list that come before the first row, in their order. M7 had the chips only; M8a puts the
 * banner, the Requests row and the favourites grid before them. Each shows only when it has something to show, so the
 * count changes at run time: code that turns list indexes into row indexes must use [InboxHeader.items] of the current
 * state, never a constant.
 */
enum class InboxHeaderItem {
    BANNER,
    REQUESTS,
    FAVOURITES,
    CHIPS,
}

object InboxHeader {
    /** The header items present, in list order. The chips are always there (they are the sticky header). */
    fun items(hasBanner: Boolean, hasRequests: Boolean, hasFavourites: Boolean): List<InboxHeaderItem> = buildList {
        if (hasBanner) add(InboxHeaderItem.BANNER)
        if (hasRequests) add(InboxHeaderItem.REQUESTS)
        if (hasFavourites) add(InboxHeaderItem.FAVOURITES)
        add(InboxHeaderItem.CHIPS)
    }
}

object InboxListIndexes {
    /**
     * The rows' own index range from the list's visible item indexes. Header items (the pinned chips stay visible) are
     * left out, and so is anything after the [rowCount] rows (the filter-empty line, which shows only when there are no
     * rows). Empty when no row is visible. [headerItemCount] is the number of header items present now.
     */
    fun rowRange(visibleItemIndexes: List<Int>, rowCount: Int, headerItemCount: Int): IntRange {
        val rowIndexes = visibleItemIndexes.filter { it >= headerItemCount && it - headerItemCount < rowCount }
        val first = rowIndexes.minOrNull() ?: return IntRange.EMPTY
        val last = rowIndexes.max()
        return (first - headerItemCount)..(last - headerItemCount)
    }
}
