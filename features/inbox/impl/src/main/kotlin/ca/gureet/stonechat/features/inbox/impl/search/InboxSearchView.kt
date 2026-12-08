/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import ca.gureet.stonechat.features.inbox.impl.R
import ca.gureet.stonechat.features.inbox.impl.components.ChatRow
import ca.gureet.stonechat.features.inbox.impl.components.InboxPill
import ca.gureet.stonechat.features.inbox.impl.ui.StonechatInboxTestTag
import ca.gureet.stonechat.features.inbox.impl.ui.stonechatInboxTestTag
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.IconButton
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.ui.strings.CommonStrings

/**
 * M8b: the search overlay, drawn by the inbox in place of its list while the search is open. The pill stays where it was,
 * now holding the text field (focused, with the cursor) between a back arrow and a clear button. Results are the inbox's
 * own chat rows, with their badges; tap opens the chat, long press opens the row sheet. There is no swipe here.
 * Back closes the overlay and clears the query.
 */
@Composable
internal fun InboxSearchView(
    state: InboxSearchState,
    onRoomClick: (RoomId) -> Unit,
    onRoomLongClick: (RoomId) -> Unit,
    modifier: Modifier = Modifier,
    requestFocus: Boolean = true,
) {
    BackHandler(enabled = state.isActive) {
        state.eventSink(InboxSearchEvent.Close)
    }
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ElementTheme.colors.bgCanvasDefault),
    ) {
        SearchPill(state = state, requestFocus = requestFocus)
        when (val results = state.results) {
            InboxSearchResults.Blank -> Message(
                text = stringResource(R.string.stonechat_inbox_search_hint),
                tag = StonechatInboxTestTag.SEARCH_HINT,
            )
            InboxSearchResults.Loading -> Unit
            is InboxSearchResults.Rows -> if (results.rows.isEmpty()) {
                Message(
                    text = stringResource(R.string.stonechat_inbox_search_empty),
                    tag = StonechatInboxTestTag.SEARCH_EMPTY,
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .stonechatInboxTestTag(StonechatInboxTestTag.SEARCH_RESULTS),
                    contentPadding = WindowInsets.navigationBars.asPaddingValues(),
                ) {
                    items(
                        items = results.rows,
                        key = { it.roomId.value },
                        contentType = { it.kind },
                    ) { row ->
                        ChatRow(
                            row = row,
                            onClick = { onRoomClick(it.roomId) },
                            onLongClick = { onRoomLongClick(it.roomId) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SearchPill(state: InboxSearchState, requestFocus: Boolean) {
    val focusRequester = remember { FocusRequester() }
    val searchLabel = stringResource(CommonStrings.action_search)
    InboxPill {
        IconButton(onClick = { state.eventSink(InboxSearchEvent.Close) }) {
            Icon(
                imageVector = CompoundIcons.ArrowLeft(),
                contentDescription = stringResource(CommonStrings.action_back),
                tint = ElementTheme.colors.iconSecondary,
            )
        }
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart,
        ) {
            BasicTextField(
                state = state.queryState,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .semantics { contentDescription = searchLabel }
                    .stonechatInboxTestTag(StonechatInboxTestTag.SEARCH_FIELD),
                textStyle = ElementTheme.typography.fontBodyLgRegular.copy(color = ElementTheme.colors.textPrimary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                lineLimits = TextFieldLineLimits.SingleLine,
                cursorBrush = SolidColor(ElementTheme.colors.textActionAccent),
                decorator = TextFieldDecorator { innerTextField ->
                    if (state.queryState.text.isEmpty()) {
                        Text(
                            text = searchLabel,
                            maxLines = 1,
                            style = ElementTheme.typography.fontBodyLgRegular,
                            color = ElementTheme.colors.textSecondary,
                        )
                    }
                    innerTextField()
                },
            )
        }
        if (state.queryState.text.isNotEmpty()) {
            IconButton(onClick = { state.eventSink(InboxSearchEvent.ClearQuery) }) {
                Icon(
                    imageVector = CompoundIcons.Close(),
                    contentDescription = stringResource(CommonStrings.a11y_clear_search_field),
                    tint = ElementTheme.colors.iconSecondary,
                )
            }
        }
    }
    if (requestFocus) {
        LaunchedEffect(Unit) {
            focusRequester.requestFocus()
        }
    }
}

@Composable
private fun Message(text: String, tag: String) {
    Text(
        text = text,
        modifier = Modifier
            .fillMaxWidth()
            .imePadding()
            .padding(horizontal = 32.dp, vertical = 48.dp)
            .stonechatInboxTestTag(tag),
        textAlign = TextAlign.Center,
        style = ElementTheme.typography.fontBodyLgRegular,
        color = ElementTheme.colors.textSecondary,
    )
}

/** The overlay with results, with a query and no match, and before any query (the hint). */
@PreviewsDayNight
@Composable
internal fun InboxSearchViewPreview(@PreviewParameter(InboxSearchStateProvider::class) state: InboxSearchState) = ElementPreview {
    InboxSearchView(state = state, onRoomClick = {}, onRoomLongClick = {}, requestFocus = false)
}
