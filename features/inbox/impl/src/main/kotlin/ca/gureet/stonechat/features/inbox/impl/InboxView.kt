/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import ca.gureet.stonechat.features.inbox.impl.actions.InboxSwipe
import ca.gureet.stonechat.features.inbox.impl.components.ChatRow
import ca.gureet.stonechat.features.inbox.impl.components.FavouritesGrid
import ca.gureet.stonechat.features.inbox.impl.components.InboxBannerView
import ca.gureet.stonechat.features.inbox.impl.components.InboxChipsRow
import ca.gureet.stonechat.features.inbox.impl.components.InboxRowMenuSheet
import ca.gureet.stonechat.features.inbox.impl.components.InboxTopBar
import ca.gureet.stonechat.features.inbox.impl.components.PlaceholderRow
import ca.gureet.stonechat.features.inbox.impl.components.RequestsRow
import ca.gureet.stonechat.features.inbox.impl.components.SwipeToReadRow
import ca.gureet.stonechat.features.inbox.impl.model.InboxBanner
import ca.gureet.stonechat.features.inbox.impl.model.InboxHeaderItem
import ca.gureet.stonechat.features.inbox.impl.model.InboxListIndexes
import ca.gureet.stonechat.features.inbox.impl.model.InboxRow
import ca.gureet.stonechat.features.inbox.impl.search.InboxSearchEvent
import ca.gureet.stonechat.features.inbox.impl.search.InboxSearchView
import ca.gureet.stonechat.features.inbox.impl.ui.StonechatInboxTestTag
import ca.gureet.stonechat.features.inbox.impl.ui.stonechatInboxTestTag
import ca.gureet.stonechat.libraries.stonechatui.StonechatPillButton
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.ButtonSize
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.OutlinedButton
import io.element.android.libraries.designsystem.theme.components.Scaffold
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarHost
import io.element.android.libraries.designsystem.utils.snackbar.rememberSnackbarHostState
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

private const val SKELETON_ROW_COUNT = 12
private const val CHIPS_KEY = "stonechat-chips"
private const val FILTER_EMPTY_KEY = "stonechat-filter-empty"
private const val BANNER_KEY = "stonechat-banner"
private const val REQUESTS_KEY = "stonechat-requests"
private const val FAVOURITES_KEY = "stonechat-favourites"

// Room left under the last row for the new chat button (56 dp high, 16 dp from the edge) and a little air.
private val LIST_BOTTOM_SPACE = 88.dp

@Composable
fun InboxView(
    state: InboxState,
    onRoomClick: (RoomId) -> Unit,
    onSettingsClick: () -> Unit,
    onNewChatClick: () -> Unit,
    // M8a: the Requests row and the recovery banners' buttons.
    onRequestsClick: () -> Unit,
    onSetUpRecoveryClick: () -> Unit,
    onConfirmRecoveryKeyClick: () -> Unit,
    modifier: Modifier = Modifier,
    // M8b: Element's leave dialogs, drawn by the node's LeaveRoomRenderer.
    leaveRoomView: @Composable () -> Unit = {},
    // M9: the empty inbox's "Connect a network" button.
    onConnectNetworkClick: () -> Unit = {},
    // M14: the push banner's "Set up".
    onSetUpPushClick: () -> Unit = {},
) {
    // Above the search switch, so the list keeps its place while the search is open.
    val lazyListState = rememberLazyListState()
    val onBannerAction: (InboxBanner) -> Unit = { banner ->
        when (banner) {
            InboxBanner.SET_UP_RECOVERY -> onSetUpRecoveryClick()
            InboxBanner.CONFIRM_RECOVERY_KEY -> onConfirmRecoveryKeyClick()
            InboxBanner.PUSH_NOT_SET_UP,
            InboxBanner.PUSH_NOTIFICATIONS_OFF,
            InboxBanner.PUSH_DISTRIBUTOR_GONE -> onSetUpPushClick()
            InboxBanner.OFFLINE,
            InboxBanner.FULL_SCREEN_INTENT,
            InboxBanner.BATTERY_OPTIMIZATION -> state.eventSink(InboxEvent.BannerAction(banner))
        }
    }
    val bannerView: @Composable () -> Unit = {
        state.banner?.let { banner ->
            InboxBannerView(
                banner = banner,
                onActionClick = onBannerAction,
                onDismissClick = { state.eventSink(InboxEvent.DismissBanner(it)) },
            )
        }
    }
    val snackbarHostState = rememberSnackbarHostState(snackbarMessage = state.snackbarMessage)
    // M8b: the search replaces the list while it is open (not drawn over it), so the hidden rows are not on screen for
    // accessibility or for the smoke test's screen dumps.
    if (state.search.isActive) {
        Box(modifier = modifier.fillMaxSize()) {
            InboxSearchView(
                state = state.search,
                onRoomClick = onRoomClick,
                onRoomLongClick = { state.eventSink(InboxEvent.ShowRowMenu(it)) },
            )
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding(),
            )
        }
    } else {
        Scaffold(
            modifier = modifier,
            topBar = {
                InboxTopBar(
                    currentUser = state.currentUser,
                    showAvatarIndicator = state.showAvatarIndicator,
                    onSettingsClick = onSettingsClick,
                    onSearchClick = { state.search.eventSink(InboxSearchEvent.Open) },
                )
            },
            floatingActionButton = {
                // M9: the empty inbox has its own "Start a Matrix chat" button.
                if (state.content != InboxContent.Empty) {
                    NewChatButton(lazyListState = lazyListState, onClick = onNewChatClick)
                }
            },
            snackbarHost = { SnackbarHost(snackbarHostState) },
        ) { padding ->
            when (val content = state.content) {
                // M8a: the banner shows over the skeleton and the empty account too (offline at the first start).
                InboxContent.Loading -> SkeletonList(contentPadding = padding, banner = bannerView)
                InboxContent.Empty -> EmptyInbox(
                    contentPadding = padding,
                    banner = bannerView,
                    onConnectNetworkClick = onConnectNetworkClick,
                    onNewChatClick = onNewChatClick,
                )
                is InboxContent.Rows -> RowList(
                    rows = content.rows,
                    state = state,
                    lazyListState = lazyListState,
                    contentPadding = padding,
                    banner = bannerView,
                    onRoomClick = onRoomClick,
                    onRequestsClick = onRequestsClick,
                )
            }
        }
    }
    state.rowMenu?.let { menu ->
        InboxRowMenuSheet(menu = menu, eventSink = state.eventSink)
    }
    leaveRoomView()
}

@Composable
private fun RowList(
    rows: ImmutableList<InboxRow>,
    state: InboxState,
    lazyListState: LazyListState,
    contentPadding: PaddingValues,
    banner: @Composable () -> Unit,
    onRoomClick: (RoomId) -> Unit,
    onRequestsClick: () -> Unit,
) {
    val chips = state.chips
    val eventSink = state.eventSink
    val headerItems = state.headerItems
    // Rows have stable keys, so the list follows its first visible row when a chat moves up. A user at the top of
    // the list should see the chat that just got a message, so keep the list at the top when it was there. This runs
    // after composition and before the new rows are measured, so the position read is still the old one.
    // M8a: item 0 is now the first header item. Scrolling to it is still "the top": a banner, the Requests row or the
    // grid that appears above the old first item then shows instead of opening above the screen.
    SideEffect {
        if (!lazyListState.isScrollInProgress && lazyListState.firstVisibleItemIndex == 0 && lazyListState.firstVisibleItemScrollOffset == 0) {
            lazyListState.requestScrollToItem(0)
        }
    }
    OnVisibleRowsChangeEffect(lazyListState, rowCount = rows.size, headerItemCount = headerItems.size) { visibleRange ->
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
        // M8a: the header items, in the order of InboxHeader.items: they scroll away with the list. Every item before the
        // first row must be one of state.headerItems, which the visible range subtracts.
        headerItems.forEach { headerItem ->
            when (headerItem) {
                InboxHeaderItem.BANNER -> item(key = BANNER_KEY, contentType = BANNER_KEY) { banner() }
                InboxHeaderItem.REQUESTS -> state.requests?.let { requests ->
                    item(key = REQUESTS_KEY, contentType = REQUESTS_KEY) {
                        RequestsRow(requests = requests, onClick = onRequestsClick)
                    }
                }
                InboxHeaderItem.FAVOURITES -> item(key = FAVOURITES_KEY, contentType = FAVOURITES_KEY) {
                    FavouritesGrid(
                        favourites = state.favourites,
                        onClick = onRoomClick,
                        onLongClick = { eventSink(InboxEvent.ShowRowMenu(it)) },
                    )
                }
                // M7: the chips stay under the top bar while the rows scroll.
                InboxHeaderItem.CHIPS -> stickyHeader(key = CHIPS_KEY, contentType = CHIPS_KEY) {
                    InboxChipsRow(chips = chips, eventSink = eventSink)
                }
            }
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
            // M8a: joined chats only; invites are on the Requests screen. M8b: a swipe marks the chat read or unread.
            SwipeToReadRow(row = row, onSwipe = { eventSink(InboxSwipe.eventFor(row)) }) {
                ChatRow(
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
private fun OnVisibleRowsChangeEffect(lazyListState: LazyListState, rowCount: Int, headerItemCount: Int, onChange: (IntRange) -> Unit) {
    val onChangeUpdated by rememberUpdatedState(onChange)
    val rowCountUpdated by rememberUpdatedState(rowCount)
    // M8a: the header items present change at run time (banner, Requests, favourites); the range follows them.
    val headerItemCountUpdated by rememberUpdatedState(headerItemCount)
    LaunchedEffect(lazyListState) {
        snapshotFlow {
            val items = lazyListState.layoutInfo.visibleItemsInfo
            val headerCount = headerItemCountUpdated
            val range = InboxListIndexes.rowRange(items.map { it.index }, rowCount = rowCountUpdated, headerItemCount = headerCount)
            range to items.filter { it.index - headerCount in range }.map { it.key }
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
private fun SkeletonList(contentPadding: PaddingValues, banner: @Composable () -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        userScrollEnabled = false,
    ) {
        item { banner() }
        items(SKELETON_ROW_COUNT) {
            PlaceholderRow()
        }
    }
}

/** M9, the mockup `Empty`: nothing yet, and two ways on: connect a network, or start a Matrix chat. */
@Composable
private fun EmptyInbox(
    contentPadding: PaddingValues,
    banner: @Composable () -> Unit,
    onConnectNetworkClick: () -> Unit,
    onNewChatClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding),
    ) {
        banner()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(start = 40.dp, end = 40.dp, bottom = 80.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .background(ElementTheme.colors.bgSubtleSecondary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = CompoundIcons.Link(),
                    contentDescription = null,
                    tint = ElementTheme.colors.iconAccentPrimary,
                    modifier = Modifier.size(32.dp),
                )
            }
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = stringResource(R.string.stonechat_inbox_empty),
                textAlign = TextAlign.Center,
                style = ElementTheme.typography.fontHeadingSmMedium,
                color = ElementTheme.colors.textPrimary,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.stonechat_inbox_empty_body),
                textAlign = TextAlign.Center,
                style = ElementTheme.typography.fontBodyLgRegular,
                color = ElementTheme.colors.textSecondary,
            )
            Spacer(modifier = Modifier.height(24.dp))
            StonechatPillButton(
                text = stringResource(R.string.stonechat_inbox_connect_network),
                onClick = onConnectNetworkClick,
                fillWidth = false,
                modifier = Modifier.stonechatInboxTestTag(StonechatInboxTestTag.EMPTY_CONNECT),
            )
            Spacer(modifier = Modifier.height(4.dp))
            TextButton(
                text = stringResource(R.string.stonechat_inbox_start_matrix_chat),
                onClick = onNewChatClick,
                modifier = Modifier.stonechatInboxTestTag(StonechatInboxTestTag.EMPTY_NEW_CHAT),
            )
        }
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
        onRequestsClick = {},
        onSetUpRecoveryClick = {},
        onConfirmRecoveryKeyClick = {},
    )
}
