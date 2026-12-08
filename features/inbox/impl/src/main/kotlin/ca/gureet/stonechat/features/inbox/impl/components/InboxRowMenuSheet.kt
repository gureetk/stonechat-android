/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.components

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import ca.gureet.stonechat.features.inbox.impl.InboxEvent
import ca.gureet.stonechat.features.inbox.impl.InboxRowMenu
import ca.gureet.stonechat.features.inbox.impl.R
import ca.gureet.stonechat.features.inbox.impl.aPreviewRowMenu
import ca.gureet.stonechat.features.inbox.impl.ui.StonechatInboxTestTag
import ca.gureet.stonechat.features.inbox.impl.ui.stonechatInboxTestTag
import ca.gureet.stonechat.features.networks.api.ManualTag
import ca.gureet.stonechat.features.networks.api.OriginSource
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.components.SimpleModalBottomSheet
import io.element.android.libraries.designsystem.components.dialogs.ListOption
import io.element.android.libraries.designsystem.components.dialogs.SingleSelectionDialog
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.Text
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

/** An item of the row sheet. M8 adds mark read or unread, favourite, mute and leave here. */
@Immutable
internal sealed interface InboxRowMenuItem {
    /** The chat's network, and where it came from. Opens the network choice. */
    data object Network : InboxRowMenuItem

    /** Forget the tag and the stored answer, and ask the bridge info again. */
    data object DetectAgain : InboxRowMenuItem
}

internal fun InboxRowMenu.items(): ImmutableList<InboxRowMenuItem> = buildList {
    add(InboxRowMenuItem.Network)
    if (canDetectAgain) add(InboxRowMenuItem.DetectAgain)
}.toImmutableList()

/**
 * M7: the long-press sheet of a chat row, in Element's bottom sheet, with the network choice in Element's single choice
 * dialog. [initialChoosing] opens the choice straight away, for the preview.
 */
@Composable
internal fun InboxRowMenuSheet(
    menu: InboxRowMenu,
    eventSink: (InboxEvent) -> Unit,
    initialChoosing: Boolean = false,
) {
    var choosing by remember(menu.roomId) { mutableStateOf(initialChoosing) }
    SimpleModalBottomSheet(
        title = menu.name ?: stringResource(R.string.stonechat_inbox_menu_untitled),
        onDismiss = { eventSink(InboxEvent.HideRowMenu) },
    ) {
        InboxRowMenuContent(
            menu = menu,
            items = menu.items(),
            onItemClick = { item ->
                when (item) {
                    InboxRowMenuItem.Network -> choosing = true
                    InboxRowMenuItem.DetectAgain -> eventSink(InboxEvent.DetectAgain(menu.roomId))
                }
            },
        )
    }
    if (choosing) {
        NetworkChoiceDialog(
            menu = menu,
            onChoose = { tag ->
                choosing = false
                eventSink(InboxEvent.SetNetworkTag(menu.roomId, tag))
            },
            onDismiss = { choosing = false },
        )
    }
}

/** The sheet's items, kept apart from the sheet so M8 can add to the list. */
@Composable
internal fun ColumnScope.InboxRowMenuContent(
    menu: InboxRowMenu,
    items: ImmutableList<InboxRowMenuItem>,
    onItemClick: (InboxRowMenuItem) -> Unit,
) {
    items.forEach { item ->
        when (item) {
            InboxRowMenuItem.Network -> ListItem(
                modifier = Modifier.stonechatInboxTestTag(StonechatInboxTestTag.ROW_MENU_NETWORK),
                leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.WebBrowser())),
                supportingContent = { Text(networkSummary(menu)) },
                onClick = { onItemClick(item) },
            ) {
                Text(stringResource(R.string.stonechat_inbox_menu_network))
            }
            InboxRowMenuItem.DetectAgain -> ListItem(
                leadingContent = ListItemContent.Icon(IconSource.Vector(CompoundIcons.Restart())),
                onClick = { onItemClick(item) },
            ) {
                Text(stringResource(R.string.stonechat_inbox_menu_detect_again))
            }
        }
    }
}

@Composable
private fun networkSummary(menu: InboxRowMenu): String {
    val network = menu.network
    val none = stringResource(R.string.stonechat_inbox_menu_none)
    return when {
        network != null -> {
            val source = when (menu.source) {
                OriginSource.MANUAL -> stringResource(R.string.stonechat_inbox_menu_source_manual)
                OriginSource.TREE -> stringResource(R.string.stonechat_inbox_menu_source_tree)
                OriginSource.BRIDGE_INFO -> stringResource(R.string.stonechat_inbox_menu_source_bridge_info)
                null -> null
            }
            listOfNotNull(network.name, source).joinToString(" · ")
        }
        menu.manualTag == ManualTag.None -> "$none · ${stringResource(R.string.stonechat_inbox_menu_source_manual)}"
        else -> none
    }
}

/** Automatic, then each network, then None. The current choice is selected. */
@Composable
private fun NetworkChoiceDialog(
    menu: InboxRowMenu,
    onChoose: (ManualTag?) -> Unit,
    onDismiss: () -> Unit,
) {
    val automatic = ListOption(
        title = stringResource(R.string.stonechat_inbox_menu_automatic),
        subtitle = stringResource(R.string.stonechat_inbox_menu_automatic_hint),
    )
    val none = ListOption(stringResource(R.string.stonechat_inbox_menu_choice_none))
    val options = buildList {
        add(automatic)
        menu.networkChoices.forEach { add(ListOption(it.name)) }
        add(none)
    }.toImmutableList()
    SingleSelectionDialog(
        title = stringResource(R.string.stonechat_inbox_menu_choose_title),
        options = options,
        initialSelection = NetworkChoices.selectedIndex(menu),
        onSelectOption = { index -> onChoose(NetworkChoices.tagAt(menu, index)) },
        onDismissRequest = onDismiss,
    )
}

/** Index arithmetic of the network choice, kept pure for the tests. */
internal object NetworkChoices {
    fun selectedIndex(menu: InboxRowMenu): Int = when (val tag = menu.manualTag) {
        null -> 0
        ManualTag.None -> menu.networkChoices.size + 1
        is ManualTag.Network -> menu.networkChoices.indexOfFirst { it.networkId == tag.networkId }
            .let { if (it < 0) 0 else it + 1 }
    }

    /** Null means Automatic. */
    fun tagAt(menu: InboxRowMenu, index: Int): ManualTag? = when {
        index <= 0 -> null
        index > menu.networkChoices.size -> ManualTag.None
        else -> ManualTag.Network(menu.networkChoices[index - 1].networkId)
    }
}

/** The network choice over the sheet, for a chat whose badge was detected. */
@PreviewsDayNight
@Composable
internal fun InboxRowMenuChoicePreview() = ElementPreview {
    InboxRowMenuSheet(menu = aPreviewRowMenu(), eventSink = {}, initialChoosing = true)
}

/** The sheet for a chat tagged "none" by the user, and for one the space tree labels. */
@PreviewsDayNight
@Composable
internal fun InboxRowMenuSheetPreview(@PreviewParameter(InboxRowMenuProvider::class) menu: InboxRowMenu) = ElementPreview {
    InboxRowMenuSheet(menu = menu, eventSink = {})
}

internal class InboxRowMenuProvider : PreviewParameterProvider<InboxRowMenu> {
    override val values: Sequence<InboxRowMenu>
        get() = sequenceOf(
            aPreviewRowMenu(network = null, source = null, manualTag = ManualTag.None),
            aPreviewRowMenu(source = OriginSource.TREE),
            aPreviewRowMenu(network = null, source = null),
        )
}
