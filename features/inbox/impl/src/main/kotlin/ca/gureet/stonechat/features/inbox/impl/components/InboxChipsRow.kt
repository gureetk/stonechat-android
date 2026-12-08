/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.components

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import ca.gureet.stonechat.features.inbox.impl.InboxEvent
import ca.gureet.stonechat.features.inbox.impl.R
import ca.gureet.stonechat.features.inbox.impl.model.InboxChips
import ca.gureet.stonechat.features.inbox.impl.ui.StonechatInboxTestTag
import ca.gureet.stonechat.features.inbox.impl.ui.stonechatInboxTestTag
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.designsystem.theme.components.Text

// Sizes from the mockup: 32 dp pills in a 44 dp touch target, 16 dp inside, 8 dp apart; the row 16 dp from the sides.
private val CHIP_HEIGHT = 32.dp
private val CHIP_TOUCH_HEIGHT = 44.dp
private val CHIP_SIDE_PADDING = 16.dp
private val CHIP_GAP = 8.dp
private val ROW_SIDE_PADDING = 16.dp

/**
 * M7: All, Unread, then one chip per network, scrolling sideways. Drawn as the list's sticky header, so it needs its own
 * background ([ElementTheme.colors.bgCanvasDefault]) to cover the rows scrolling under it.
 *
 * Colours (tokens, Night values in brackets): the selected chip is `bgActionPrimaryRest` (#EDEDEE) with
 * `textOnSolidPrimary` (the canvas) in medium weight; the others are `bgSubtleSecondary` (#222224) with `textPrimary`
 * (#EDEDEE; the mockup's #D0D0D3 has no text token) in regular weight.
 */
@Composable
internal fun InboxChipsRow(
    chips: InboxChips,
    eventSink: (InboxEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .stonechatInboxTestTag(StonechatInboxTestTag.CHIPS)
            .fillMaxWidth()
            .background(ElementTheme.colors.bgCanvasDefault)
            .horizontalScroll(rememberScrollState())
            .padding(start = ROW_SIDE_PADDING, end = ROW_SIDE_PADDING, top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(CHIP_GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val selection = chips.selection
        InboxChip(
            text = stringResource(R.string.stonechat_inbox_chip_all),
            selected = selection.isAll,
            onClick = { eventSink(InboxEvent.SelectAllChip) },
        )
        InboxChip(
            text = stringResource(R.string.stonechat_inbox_chip_unread),
            selected = selection.unread,
            onClick = { eventSink(InboxEvent.ToggleUnreadChip) },
        )
        chips.networks.forEach { chip ->
            InboxChip(
                text = chip.name,
                selected = selection.networkId == chip.networkId,
                onClick = { eventSink(InboxEvent.SelectNetworkChip(chip.networkId)) },
            )
        }
    }
}

@Composable
private fun InboxChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .stonechatInboxTestTag(StonechatInboxTestTag.CHIP)
            .height(CHIP_TOUCH_HEIGHT)
            .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onClick() }),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .height(CHIP_HEIGHT)
                .background(
                    color = if (selected) ElementTheme.colors.bgActionPrimaryRest else ElementTheme.colors.bgSubtleSecondary,
                    shape = RoundedCornerShape(CHIP_HEIGHT / 2),
                )
                .padding(horizontal = CHIP_SIDE_PADDING),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                maxLines = 1,
                style = if (selected) ElementTheme.typography.fontBodyMdMedium else ElementTheme.typography.fontBodyMdRegular,
                color = if (selected) ElementTheme.colors.textOnSolidPrimary else ElementTheme.colors.textPrimary,
            )
        }
    }
}
