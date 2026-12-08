/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import ca.gureet.stonechat.features.inbox.impl.components.ChatRow
import ca.gureet.stonechat.features.inbox.impl.components.InboxChipsRow
import ca.gureet.stonechat.features.inbox.impl.components.InboxRowMenuSheet
import ca.gureet.stonechat.features.inbox.impl.components.InboxTopBar
import ca.gureet.stonechat.features.inbox.impl.components.InviteRow
import ca.gureet.stonechat.features.inbox.impl.components.PlaceholderRow
import ca.gureet.stonechat.features.inbox.impl.model.INBOX_HEADER_ITEM_COUNT
import ca.gureet.stonechat.features.inbox.impl.model.InboxChips
import ca.gureet.stonechat.features.inbox.impl.model.InboxListIndexes
import ca.gureet.stonechat.features.inbox.impl.model.InboxRow
import ca.gureet.stonechat.features.inbox.impl.model.InboxRowKind
import ca.gureet.stonechat.features.inbox.impl.ui.StonechatInboxTestTag
import ca.gureet.stonechat.features.inbox.impl.ui.stonechatInboxTestTag
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.ButtonSize
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.OutlinedButton
import io.element.android.libraries.designsystem.theme.components.Scaffold
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarHost
import io.element.android.libraries.designsystem.utils.snackbar.rememberSnackbarHostState
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

private const val SKELETON_ROW_COUNT = 12
private const val CHIPS_KEY = "stonechat-chips"
private const val FILTER_EMPTY_KEY = "stonechat-filter-empty"

// Room left under the last row for the new chat button (56 dp high, 16 dp from the edge) and a little air.
private val LIST_BOTTOM_SPACE = 88.dp

@Composable
fun InboxView(
    state: InboxState,
    onRoomClick: (RoomId) -> Unit,
    onSettingsClick: () -> Unit,
    onNewChatClick: () -> Unit,
    acceptDeclineInviteView: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lazyListState = rememberLazyListState()
    val snackbarHostState = rememberSnackbarHostState(snackbarMessage = state.snackbarMessage)
    Scaffold(
        modifier = modifier,
        topBar = {
            InboxTopBar(
                currentUser = state.currentUser,
                showAvatarIndicator = state.showAvatarIndicator,
                onSettingsClick = onSettingsClick,
            )
        },
        floatingActionButton = {
            NewChatButton(lazyListState = lazyListState, onClick = onNewChatClick)
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        when (val content = state.content) {
            InboxContent.Loading -> SkeletonList(contentPadding = padding)
            InboxContent.Empty -> EmptyInbox(contentPadding = padding)
            is InboxContent.Rows -> RowList(
                rows = content.rows,
                chips = state.chips,
                lazyListState = lazyListState,
                contentPadding = padding,
                hideInviteAvatars = state.hideInviteAvatars,
                onRoomClick = onRoomClick,
                eventSink = state.eventSink,
            )
        }
    }
    state.rowMenu?.let { menu ->
        InboxRowMenuSheet(menu = menu, eventSink = state.eventSink)
    }
    acceptDeclineInviteView()
}

@Composable
private fun RowList(
    rows: ImmutableList<InboxRow>,
    chips: InboxChips,
    lazyListState: LazyListState,
    contentPadding: PaddingValues,
    hideInviteAvatars: Boolean,
    onRoomClick: (RoomId) -> Unit,
    eventSink: (InboxEvent) -> Unit,
) {
    // Rows have stable keys, so the list follows its first visible row when a chat moves up. A user at the top of
    // the list should see the chat that just got a message, so keep the list at the top when it was there. This runs
    // after composition and before the new rows are measured, so the position read is still the old one.
    SideEffect {
        if (!lazyListState.isScrollInProgress && lazyListState.firstVisibleItemIndex == 0 && lazyListState.firstVisibleItemScrollOffset == 0) {
            lazyListState.requestScrollToItem(0)
        }
    }
    OnVisibleRowsChangeEffect(lazyListState, rowCount = rows.size) { visibleRange ->
        eventSink(InboxEvent.UpdateVisibleRange(visibleRange))
    }
    LazyColumn(
        state = lazyListState,
        // The top padding goes outside the list, so the sticky chips stop under the top bar and not behind it.
        modifier = Modifier
            .fillMaxSize()
            .padding(top = contentPadding.calculateTopPadding())
            .stonechatInboxTestTag(StonechatInboxTestTag.LIST),
        contentPadding = contentPadding.withExtraBottom(),
    ) {
        // M7: the chips stay under the top bar while the rows scroll. M8 puts its header items before them; every item
        // before the first row counts in INBOX_HEADER_ITEM_COUNT.
        stickyHeader(key = CHIPS_KEY, contentType = CHIPS_KEY) {
            InboxChipsRow(chips = chips, eventSink = eventSink)
        }
        if (rows.isEmpty() && !chips.selection.isAll) {
            item(key = FILTER_EMPTY_KEY, contentType = FILTER_EMPTY_KEY) {
                FilterEmpty(onShowAllClick = { eventSink(InboxEvent.SelectAllChip) })
            }
        }
        items(
            items = rows,
            key = { it.roomId.value },
            contentType = { it.kind },
        ) { row ->
            when (row.kind) {
                InboxRowKind.INVITE -> InviteRow(
                    row = row,
                    hideAvatarImage = hideInviteAvatars,
                    onAcceptClick = { invite -> invite.inviteData?.let { eventSink(InboxEvent.AcceptInvite(it)) } },
                    onDeclineClick = { invite -> invite.inviteData?.let { eventSink(InboxEvent.DeclineInvite(it)) } },
                )
                InboxRowKind.CHAT,
                InboxRowKind.KNOCKED -> ChatRow(
                    row = row,
                    onClick = { onRoomClick(it.roomId) },
                    onLongClick = { eventSink(InboxEvent.ShowRowMenu(it.roomId)) },
                )
            }
        }
    }
}

/**
 * Element's `OnVisibleRangeChangeEffect` takes the first visible item and the count, which goes wrong with a sticky
 * header: the pinned chips stay in the visible items at index 0. This one sends the rows' own indexes, again whenever
 * other rows come into the same range (a new chat at the top), so their network is asked for without a scroll.
 */
@Composable
private fun OnVisibleRowsChangeEffect(lazyListState: LazyListState, rowCount: Int, onChange: (IntRange) -> Unit) {
    val onChangeUpdated by rememberUpdatedState(onChange)
    val rowCountUpdated by rememberUpdatedState(rowCount)
    LaunchedEffect(lazyListState) {
        snapshotFlow {
            val items = lazyListState.layoutInfo.visibleItemsInfo
            val range = InboxListIndexes.rowRange(items.map { it.index }, rowCount = rowCountUpdated)
            range to items.filter { it.index - INBOX_HEADER_ITEM_COUNT in range }.map { it.key }
        }
            .distinctUntilChanged()
            .collectLatest { (range, _) -> onChangeUpdated(range) }
    }
}

/** The empty state of a filter with no chats. Never used for an empty account (M9). */
@Composable
private fun FilterEmpty(onShowAllClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = stringResource(R.string.stonechat_inbox_filter_empty),
            textAlign = TextAlign.Center,
            style = ElementTheme.typography.fontBodyLgRegular,
            color = ElementTheme.colors.textSecondary,
        )
        OutlinedButton(
            text = stringResource(R.string.stonechat_inbox_show_all),
            size = ButtonSize.Medium,
            onClick = onShowAllClick,
            modifier = Modifier.stonechatInboxTestTag(StonechatInboxTestTag.SHOW_ALL),
        )
    }
}

@Composable
private fun SkeletonList(contentPadding: PaddingValues) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        userScrollEnabled = false,
    ) {
        items(SKELETON_ROW_COUNT) {
            PlaceholderRow()
        }
    }
}

@Composable
private fun EmptyInbox(contentPadding: PaddingValues) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .padding(horizontal = 32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.stonechat_inbox_empty),
            textAlign = TextAlign.Center,
            style = ElementTheme.typography.fontBodyLgRegular,
            color = ElementTheme.colors.textSecondary,
        )
    }
}

/** The accent pill at the bottom right. It shrinks to its icon while the list scrolls down. */
@Composable
private fun NewChatButton(
    lazyListState: LazyListState,
    onClick: () -> Unit,
) {
    val expanded by remember {
        derivedStateOf { !lazyListState.canScrollBackward || lazyListState.lastScrolledBackward }
    }
    ExtendedFloatingActionButton(
        text = { Text(text = stringResource(R.string.stonechat_inbox_new_chat), style = ElementTheme.typography.fontBodyLgMedium) },
        icon = { Icon(imageVector = CompoundIcons.Compose(), contentDescription = null) },
        onClick = onClick,
        expanded = expanded,
        modifier = Modifier.stonechatInboxTestTag(StonechatInboxTestTag.NEW_CHAT),
        shape = CircleShape,
        containerColor = ElementTheme.colors.bgAccentRest,
        contentColor = ElementTheme.colors.textOnSolidPrimary,
    )
}

@Composable
private fun PaddingValues.withExtraBottom(): PaddingValues {
    val layoutDirection = LocalLayoutDirection.current
    return PaddingValues(
        start = calculateStartPadding(layoutDirection),
        top = 0.dp,
        end = calculateEndPadding(layoutDirection),
        bottom = calculateBottomPadding() + LIST_BOTTOM_SPACE,
    )
}

@PreviewsDayNight
@Composable
internal fun InboxViewPreview(@PreviewParameter(InboxStateProvider::class) state: InboxState) = ElementPreview {
    InboxView(
        state = state,
        onRoomClick = {},
        onSettingsClick = {},
        onNewChatClick = {},
        acceptDeclineInviteView = {},
    )
}
