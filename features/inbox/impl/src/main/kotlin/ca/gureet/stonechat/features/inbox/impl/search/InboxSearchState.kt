/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.search

import androidx.compose.runtime.Immutable
import ca.gureet.stonechat.features.inbox.impl.model.InboxRow
import kotlinx.collections.immutable.ImmutableList

/** M8b: the search overlay over the inbox. Closed, it shows nothing and runs no room list. */
data class InboxSearchState(
    val isActive: Boolean,
    val query: String,
    val results: InboxSearchResults,
    val eventSink: (InboxSearchEvent) -> Unit,
)

@Immutable
sealed interface InboxSearchResults {
    /** No query yet: the overlay shows a hint line. */
    data object Blank : InboxSearchResults

    /** A query was typed and its first results have not arrived. */
    data object Loading : InboxSearchResults

    /** The matching chats; empty is "No chats match". */
    data class Rows(val rows: ImmutableList<InboxRow>) : InboxSearchResults
}

sealed interface InboxSearchEvent {
    /** The pill was tapped. */
    data object Open : InboxSearchEvent

    /** Back, or the back arrow. Clears the query. */
    data object Close : InboxSearchEvent

    data class UpdateQuery(val query: String) : InboxSearchEvent
}
