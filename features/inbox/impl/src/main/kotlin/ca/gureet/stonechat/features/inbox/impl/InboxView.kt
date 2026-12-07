/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import ca.gureet.stonechat.features.inbox.impl.components.ChatRow
import ca.gureet.stonechat.features.inbox.impl.components.InboxTopBar
import ca.gureet.stonechat.features.inbox.impl.components.InviteRow
import ca.gureet.stonechat.features.inbox.impl.components.PlaceholderRow
import ca.gureet.stonechat.features.inbox.impl.model.InboxRow
import ca.gureet.stonechat.features.inbox.impl.model.InboxRowKind
import ca.gureet.stonechat.features.inbox.impl.ui.StonechatInboxTestTag
import ca.gureet.stonechat.features.inbox.impl.ui.stonechatInboxTestTag
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Scaffold
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.utils.OnVisibleRangeChangeEffect
import io.element.android.libraries.designsystem.utils.snackbar.SnackbarHost
import io.element.android.libraries.designsystem.utils.snackbar.rememberSnackbarHostState
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.collections.immutable.ImmutableList

private const val SKELETON_ROW_COUNT = 12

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
                lazyListState = lazyListState,
                contentPadding = padding,
                hideInviteAvatars = state.hideInviteAvatars,
                onRoomClick = onRoomClick,
                eventSink = state.eventSink,
            )
        }
    }
    acceptDeclineInviteView()
}

@Composable
private fun RowList(
    rows: ImmutableList<InboxRow>,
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
    OnVisibleRangeChangeEffect(lazyListState) { visibleRange ->
        eventSink(InboxEvent.UpdateVisibleRange(visibleRange))
    }
    LazyColumn(
        state = lazyListState,
        modifier = Modifier
            .fillMaxSize()
            .stonechatInboxTestTag(StonechatInboxTestTag.LIST),
        contentPadding = contentPadding.withExtraBottom(),
    ) {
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
                )
            }
        }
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
        top = calculateTopPadding(),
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
