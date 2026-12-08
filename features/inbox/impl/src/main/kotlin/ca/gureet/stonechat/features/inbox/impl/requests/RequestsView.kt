/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.requests

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import ca.gureet.stonechat.features.inbox.impl.R
import ca.gureet.stonechat.features.inbox.impl.components.InviteRow
import ca.gureet.stonechat.features.inbox.impl.components.PlaceholderRow
import ca.gureet.stonechat.features.inbox.impl.ui.StonechatInboxTestTag
import ca.gureet.stonechat.features.inbox.impl.ui.stonechatInboxTestTag
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.designsystem.components.button.BackButton
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Scaffold
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TopAppBar

/**
 * M8a: the Requests screen: a top bar with back, then the invites as M5's invite rows (Accept and Decline). When the
 * last one goes, one line says so. [acceptDeclineInviteView] is Element's shared view (confirmation and progress).
 */
@Composable
fun RequestsView(
    state: RequestsState,
    onBackClick: () -> Unit,
    acceptDeclineInviteView: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                titleStr = stringResource(R.string.stonechat_inbox_requests),
                navigationIcon = { BackButton(onClick = onBackClick) },
            )
        },
    ) { padding ->
        val rows = state.rows
        when {
            rows == null -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                userScrollEnabled = false,
            ) {
                items(3) { PlaceholderRow() }
            }
            rows.isEmpty() -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.stonechat_inbox_requests_empty),
                    modifier = Modifier.stonechatInboxTestTag(StonechatInboxTestTag.REQUESTS_EMPTY),
                    textAlign = TextAlign.Center,
                    style = ElementTheme.typography.fontBodyLgRegular,
                    color = ElementTheme.colors.textSecondary,
                )
            }
            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .stonechatInboxTestTag(StonechatInboxTestTag.REQUESTS_LIST),
                contentPadding = padding,
            ) {
                items(items = rows, key = { it.roomId.value }) { row ->
                    InviteRow(
                        row = row,
                        hideAvatarImage = state.hideInviteAvatars,
                        onAcceptClick = { invite -> invite.inviteData?.let { state.eventSink(RequestsEvent.AcceptInvite(it)) } },
                        onDeclineClick = { invite -> invite.inviteData?.let { state.eventSink(RequestsEvent.DeclineInvite(it)) } },
                    )
                }
            }
        }
    }
    acceptDeclineInviteView()
}

@PreviewsDayNight
@Composable
internal fun RequestsViewPreview(@PreviewParameter(RequestsStateProvider::class) state: RequestsState) = ElementPreview {
    RequestsView(state = state, onBackClick = {}, acceptDeclineInviteView = {})
}
