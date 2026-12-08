/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.picker

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import ca.gureet.stonechat.features.networks.impl.R
import ca.gureet.stonechat.features.networks.impl.list.EmptyReason
import ca.gureet.stonechat.features.networks.impl.ui.stonechatTestTag
import ca.gureet.stonechat.libraries.stonechatui.StonechatPillButton
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton

/** Test tags used by the smoke flows. */
object PickNetworksTestTags {
    const val SCREEN = "stonechat-picker"
    const val TILE = "stonechat-picker-tile"
    const val SKIP = "stonechat-picker-skip"
    const val DONE = "stonechat-picker-done"
}

private val TILE_SIZE = 72.dp

/** The mockup `PickNetworks`: three columns of round tiles, the footer sentence and Skip for now. */
@Composable
fun PickNetworksView(
    state: PickNetworksState,
    onTileClick: (NetworkTile) -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ElementTheme.colors.bgCanvasDefault)
            .systemBarsPadding()
            .stonechatTestTag(PickNetworksTestTags.SCREEN),
    ) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Header()
            }
            when (state.emptyReason) {
                EmptyReason.LOADING -> item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                EmptyReason.NONE_PUBLISHED -> item(span = { GridItemSpan(maxLineSpan) }) {
                    Message(
                        title = stringResource(R.string.screen_stonechat_picker_none_title),
                        body = stringResource(R.string.screen_stonechat_picker_none_body),
                    )
                }
                EmptyReason.COULD_NOT_ASK -> item(span = { GridItemSpan(maxLineSpan) }) {
                    Message(
                        title = stringResource(R.string.screen_stonechat_picker_could_not_ask_title),
                        body = stringResource(R.string.screen_stonechat_picker_could_not_ask_body),
                        action = {
                            TextButton(
                                text = stringResource(R.string.screen_stonechat_action_try_again),
                                onClick = { state.eventSink(PickNetworksEvent.Retry) },
                            )
                        },
                    )
                }
                null -> items(state.tiles, key = { it.bridgeUrl }) { tile ->
                    Tile(tile = tile, onClick = { onTileClick(tile) })
                }
            }
        }
        Footer(anyConnected = state.anyConnected, onDone = onDone)
    }
}

@Composable
private fun Header() {
    Column(modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 56.dp, bottom = 40.dp)) {
        Text(
            text = stringResource(R.string.screen_stonechat_picker_title),
            style = ElementTheme.typography.fontHeadingLgBold.copy(fontWeight = FontWeight.Medium),
            color = ElementTheme.colors.textPrimary,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.screen_stonechat_picker_intro),
            style = ElementTheme.typography.fontBodyLgRegular,
            color = ElementTheme.colors.textSecondary,
        )
    }
}

@Composable
private fun Tile(tile: NetworkTile, onClick: () -> Unit) {
    val tappable = tile.status == TileStatus.AVAILABLE || tile.status == TileStatus.NEEDS_ATTENTION
    val connectedDescription = if (tile.status == TileStatus.CONNECTED) {
        stringResource(R.string.screen_stonechat_picker_connected, tile.name)
    } else {
        null
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (tile.status == TileStatus.UNAVAILABLE) 0.5f else 1f)
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = tappable, role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { connectedDescription?.let { contentDescription = it } }
            .stonechatTestTag(PickNetworksTestTags.TILE),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            Avatar(
                avatarData = AvatarData(id = tile.networkId, name = tile.name, url = tile.iconMxcUrl, size = AvatarSize.RoomListItem),
                avatarType = AvatarType.User,
                forcedAvatarSize = TILE_SIZE,
            )
            if (tile.status == TileStatus.CONNECTED) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(24.dp)
                        .background(ElementTheme.colors.bgAccentRest, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = CompoundIcons.Check(),
                        contentDescription = null,
                        tint = ElementTheme.colors.textOnSolidPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = tile.name,
            style = ElementTheme.typography.fontBodyMdMedium,
            color = ElementTheme.colors.textPrimary,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (tile.status == TileStatus.NEEDS_ATTENTION) {
            Text(
                text = stringResource(R.string.screen_stonechat_picker_sign_in_again),
                style = ElementTheme.typography.fontBodySmRegular,
                color = ElementTheme.colors.textWarningPrimary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun Message(title: String, body: String, action: @Composable () -> Unit = {}) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = title, style = ElementTheme.typography.fontBodyLgMedium, color = ElementTheme.colors.textPrimary, textAlign = TextAlign.Center)
        Text(text = body, style = ElementTheme.typography.fontBodyMdRegular, color = ElementTheme.colors.textSecondary, textAlign = TextAlign.Center)
        action()
    }
}

@Composable
private fun Footer(anyConnected: Boolean, onDone: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, bottom = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.screen_stonechat_picker_footer),
            style = ElementTheme.typography.fontBodySmRegular,
            color = ElementTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        if (anyConnected) {
            StonechatPillButton(
                text = stringResource(R.string.screen_stonechat_picker_done),
                onClick = onDone,
                modifier = Modifier.stonechatTestTag(PickNetworksTestTags.DONE),
            )
        } else {
            TextButton(
                text = stringResource(R.string.screen_stonechat_picker_skip),
                onClick = onDone,
                modifier = Modifier.stonechatTestTag(PickNetworksTestTags.SKIP),
            )
        }
    }
}

@PreviewsDayNight
@Composable
internal fun PickNetworksViewPreview(@PreviewParameter(PickNetworksStateProvider::class) state: PickNetworksState) = ElementPreview {
    PickNetworksView(state = state, onTileClick = {}, onDone = {})
}
