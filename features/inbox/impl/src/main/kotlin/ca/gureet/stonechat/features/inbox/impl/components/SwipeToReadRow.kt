/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ca.gureet.stonechat.features.inbox.impl.R
import ca.gureet.stonechat.features.inbox.impl.model.InboxRow
import ca.gureet.stonechat.features.inbox.impl.previewRowsCommon
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import kotlinx.coroutines.launch

/**
 * M8b: how far a row must be dragged, as a share of its width, before letting go marks it. Material's default is a
 * quarter; a larger share keeps a slanted vertical scroll or a short drag from toggling a chat by accident.
 */
private const val SWIPE_THRESHOLD_FRACTION = 0.4f

/**
 * M8b: a chat row that marks the chat read or unread when swiped from start to end (Material's `SwipeToDismissBox`,
 * material3 1.5.0-rc01 in this build). The action is [onSwipe], which the inbox sets to the sheet's own event
 * (InboxSwipe.eventFor). After the row has slid out it snaps back. There is no swipe from end to start (left for archive,
 * which is out of the first version). The row is drawn on the canvas colour, so the action shows only where it moved.
 */
@Composable
internal fun SwipeToReadRow(
    row: InboxRow,
    onSwipe: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val coroutineScope = rememberCoroutineScope()
    // Both arguments given, so the call resolves to the overload without the deprecated confirmValueChange.
    val state = rememberSwipeToDismissBoxState(
        initialValue = SwipeToDismissBoxValue.Settled,
        positionalThreshold = { totalDistance -> totalDistance * SWIPE_THRESHOLD_FRACTION },
    )
    val onSwipeUpdated by rememberUpdatedState(onSwipe)
    // SwipeToDismissBox restarts its effect when this lambda changes, which would run the action twice while the row
    // recomposes with its new state and has not snapped back yet. Remembered, it is one lambda for the row's life.
    val onDismiss: (SwipeToDismissBoxValue) -> Unit = remember(state) {
        { direction ->
            if (direction == SwipeToDismissBoxValue.StartToEnd) {
                onSwipeUpdated()
            }
            coroutineScope.launch { state.reset() }
        }
    }
    SwipeToDismissBox(
        state = state,
        modifier = modifier,
        enableDismissFromStartToEnd = true,
        enableDismissFromEndToStart = false,
        backgroundContent = { SwipeToReadBackground(markAsRead = row.hasNewContent) },
        onDismiss = onDismiss,
    ) {
        Box(modifier = Modifier.background(ElementTheme.colors.bgCanvasDefault)) {
            content()
        }
    }
}

/** What the swipe uncovers: the action's icon and a short label, on the accent colour. */
@Composable
internal fun SwipeToReadBackground(markAsRead: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxSize()
            .background(ElementTheme.colors.bgAccentRest)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            modifier = Modifier.size(24.dp),
            imageVector = if (markAsRead) CompoundIcons.MarkAsRead() else CompoundIcons.MarkAsUnread(),
            contentDescription = null,
            tint = ElementTheme.colors.textOnSolidPrimary,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = stringResource(if (markAsRead) R.string.stonechat_inbox_swipe_read else R.string.stonechat_inbox_swipe_unread),
            style = ElementTheme.typography.fontBodyMdMedium,
            color = ElementTheme.colors.textOnSolidPrimary,
        )
    }
}

/**
 * A row stopped mid-swipe, drawn by hand (a preview cannot drag): an unread chat about to be marked read, then a read chat
 * about to be marked unread.
 */
@PreviewsDayNight
@Composable
internal fun SwipeToReadRowPreview() = ElementPreview {
    val rows = previewRowsCommon()
    Column {
        listOf(rows[1], rows[0]).forEach { row ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(INBOX_ROW_HEIGHT),
            ) {
                SwipeToReadBackground(markAsRead = row.hasNewContent)
                Box(
                    modifier = Modifier
                        .offset(x = 120.dp)
                        .background(ElementTheme.colors.bgCanvasDefault),
                ) {
                    ChatRow(row = row, onClick = {})
                }
            }
        }
    }
}
