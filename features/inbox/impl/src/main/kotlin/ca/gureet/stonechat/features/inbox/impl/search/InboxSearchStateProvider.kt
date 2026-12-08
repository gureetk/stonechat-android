/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.search

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import ca.gureet.stonechat.features.inbox.impl.previewRowsBadges
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

/** M8b: 0 results with badges (unread and muted among them), 1 a query with no match, 2 the hint before any query. */
class InboxSearchStateProvider : PreviewParameterProvider<InboxSearchState> {
    override val values: Sequence<InboxSearchState>
        get() = sequenceOf(
            anInboxSearchState(
                query = "o",
                results = InboxSearchResults.Rows(previewRowsBadges().filter { it.name.orEmpty().contains("o", ignoreCase = true) }.toImmutableList()),
            ),
            anInboxSearchState(query = "Quartet", results = InboxSearchResults.Rows(persistentListOf())),
            anInboxSearchState(query = "", results = InboxSearchResults.Blank),
        )
}

internal fun anInboxSearchState(
    isActive: Boolean = true,
    query: String = "",
    results: InboxSearchResults = InboxSearchResults.Blank,
) = InboxSearchState(
    isActive = isActive,
    queryState = TextFieldState(query),
    query = query,
    results = results,
    eventSink = {},
)
