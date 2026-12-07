/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import ca.gureet.stonechat.features.networks.impl.R
import ca.gureet.stonechat.features.networks.impl.ui.stonechatTestTag
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.components.ProgressDialog
import io.element.android.libraries.designsystem.components.SimpleModalBottomSheet
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.components.button.BackButton
import io.element.android.libraries.designsystem.components.dialogs.ConfirmationDialog
import io.element.android.libraries.designsystem.components.dialogs.ErrorDialog
import io.element.android.libraries.designsystem.components.dialogs.TextFieldDialog
import io.element.android.libraries.designsystem.components.list.ListItemContent
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.ButtonSize
import io.element.android.libraries.designsystem.theme.components.CircularProgressIndicator
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.IconSource
import io.element.android.libraries.designsystem.theme.components.LinearProgressIndicator
import io.element.android.libraries.designsystem.theme.components.ListItem
import io.element.android.libraries.designsystem.theme.components.ListItemStyle
import io.element.android.libraries.designsystem.theme.components.OutlinedButton
import io.element.android.libraries.designsystem.theme.components.Scaffold
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextButton
import io.element.android.libraries.designsystem.theme.components.TopAppBar

/** Test tags used by the smoke flows. */
object NetworksListTestTags {
    const val ADD_BRIDGE = "stonechat-networks-add-bridge"
    const val SECTION_CONNECTED = "stonechat-networks-connected"
    const val SECTION_ATTENTION = "stonechat-networks-attention"
    const val SECTION_AVAILABLE = "stonechat-networks-available"
}

@Composable
fun NetworksListView(
    state: NetworksListState,
    onBackClick: () -> Unit,
    onConnect: (bridgeUrl: String, existingLoginId: String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                titleStr = stringResource(R.string.screen_stonechat_networks_title),
                navigationIcon = { BackButton(onClick = onBackClick) },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.padding(padding)) {
            if (state.isRefreshing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            } else {
                Spacer(Modifier.height(4.dp))
            }
            LazyColumn(modifier = Modifier.fillMaxWidth()) {
                item {
                    Text(
                        text = stringResource(R.string.screen_stonechat_networks_intro),
                        style = ElementTheme.typography.fontBodyMdRegular,
                        color = ElementTheme.colors.textSecondary,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
                    )
                }
                when (state.emptyReason) {
                    null -> Unit
                    EmptyReason.LOADING -> item { Loading() }
                    EmptyReason.NONE_PUBLISHED -> item {
                        Empty(
                            title = stringResource(R.string.screen_stonechat_networks_none_title),
                            body = stringResource(R.string.screen_stonechat_networks_none_body),
                        )
                    }
                    EmptyReason.COULD_NOT_ASK -> item {
                        Empty(
                            title = stringResource(R.string.screen_stonechat_networks_could_not_ask_title),
                            body = stringResource(R.string.screen_stonechat_networks_could_not_ask_body),
                        ) {
                            OutlinedButton(
                                text = stringResource(R.string.screen_stonechat_action_try_again),
                                size = ButtonSize.Medium,
                                onClick = { state.eventSink(NetworksListEvent.Refresh) },
                            )
                        }
                    }
                }
                section(
                    title = R.string.screen_stonechat_networks_section_connected,
                    tag = NetworksListTestTags.SECTION_CONNECTED,
                    rows = state.connected,
                ) { row -> NetworkRowItem(row, onClick = { state.eventSink(NetworksListEvent.SelectRow(row)) }) }
                section(
                    title = R.string.screen_stonechat_networks_section_attention,
                    tag = NetworksListTestTags.SECTION_ATTENTION,
                    rows = state.needsAttention,
                ) { row -> NetworkRowItem(row, onClick = { state.eventSink(NetworksListEvent.SelectRow(row)) }) }
                section(
                    title = R.string.screen_stonechat_networks_section_available,
                    tag = NetworksListTestTags.SECTION_AVAILABLE,
                    rows = state.available,
                ) { row ->
                    NetworkRowItem(
                        row = row,
                        onClick = {
                            if (row.isManual) state.eventSink(NetworksListEvent.SelectRow(row)) else if (row.canConnect) onConnect(row.bridgeUrl, null)
                        },
                        trailing = if (row.canConnect) {
                            {
                                OutlinedButton(
                                    text = stringResource(R.string.screen_stonechat_networks_connect),
                                    size = ButtonSize.Small,
                                    onClick = { onConnect(row.bridgeUrl, null) },
                                )
                            }
                        } else {
                            null
                        },
                    )
                }
                item { Footer(onAddBridge = { state.eventSink(NetworksListEvent.AddBridge) }) }
            }
        }
    }

    state.selectedRow?.let { row -> RowSheet(row = row, state = state, onConnect = onConnect) }
    NetworksDialogs(state)
}

private fun LazyListScope.section(
    title: Int,
    tag: String,
    rows: List<NetworkRow>,
    rowContent: @Composable (NetworkRow) -> Unit,
) {
    if (rows.isEmpty()) return
    item(key = tag) {
        Text(
            text = stringResource(title),
            style = ElementTheme.typography.fontBodySmRegular,
            color = ElementTheme.colors.textSecondary,
            modifier = Modifier
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)
                .stonechatTestTag(tag),
        )
    }
    items(rows, key = { "$tag/${it.key}" }) { rowContent(it) }
}

@Composable
private fun NetworkRowItem(
    row: NetworkRow,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    ListItem(
        leadingContent = ListItemContent.Custom {
            Avatar(
                avatarData = AvatarData(id = row.networkId, name = row.networkName, url = row.iconMxcUrl, size = AvatarSize.RoomListItem),
                avatarType = AvatarType.User,
                forcedAvatarSize = 44.dp,
            )
        },
        trailingContent = trailing?.let { ListItemContent.Custom { _ -> it() } }
            ?: ListItemContent.Icon(IconSource.Vector(CompoundIcons.ChevronRight())),
        supportingContent = row.supportingText()?.let { text ->
            {
                if (row.status.isProblem()) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(
                            imageVector = CompoundIcons.Warning(),
                            contentDescription = null,
                            tint = ElementTheme.colors.iconCriticalPrimary,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(text = text, color = ElementTheme.colors.textCriticalPrimary)
                    }
                } else {
                    Text(text = text)
                }
            }
        },
        onClick = onClick,
    ) {
        Text(text = row.networkName, style = ElementTheme.typography.fontBodyLgMedium)
    }
}

private fun RowStatus.isProblem() = this in setOf(
    RowStatus.SIGNED_OUT,
    RowStatus.LOGIN_ERROR,
    RowStatus.UNREACHABLE,
    RowStatus.UNAUTHORISED,
    RowStatus.NOT_ALLOWED,
    RowStatus.BRIDGE_ERROR,
)

@Composable
private fun NetworkRow.supportingText(): String? = when (status) {
    RowStatus.NOT_CONNECTED -> if (isManual) stringResource(R.string.screen_stonechat_networks_added_by_you) else null
    RowStatus.CONNECTED -> accountName ?: stringResource(R.string.screen_stonechat_networks_status_connected)
    RowStatus.CONNECTING -> stringResource(R.string.screen_stonechat_networks_status_connecting)
    RowStatus.RECONNECTING -> stringResource(R.string.screen_stonechat_networks_status_reconnecting)
    RowStatus.SIGNED_OUT -> stringResource(R.string.screen_stonechat_networks_status_signed_out)
    RowStatus.LOGIN_ERROR -> stringResource(R.string.screen_stonechat_networks_status_login_error)
    RowStatus.UNREACHABLE -> stringResource(R.string.screen_stonechat_error_cannot_reach)
    RowStatus.UNAUTHORISED -> stringResource(R.string.screen_stonechat_error_sign_in_refused)
    RowStatus.NOT_ALLOWED -> stringResource(R.string.screen_stonechat_error_not_allowed)
    RowStatus.BRIDGE_ERROR -> stringResource(R.string.screen_stonechat_networks_status_bridge_error)
}

@Composable
private fun RowSheet(
    row: NetworkRow,
    state: NetworksListState,
    onConnect: (bridgeUrl: String, existingLoginId: String?) -> Unit,
) {
    val close = { state.eventSink(NetworksListEvent.CloseSheet) }
    SimpleModalBottomSheet(
        title = listOfNotNull(row.networkName, row.accountName).joinToString(" · "),
        onDismiss = close,
    ) {
        val needsSignIn = row.loginId != null && (row.status == RowStatus.SIGNED_OUT || row.status == RowStatus.LOGIN_ERROR)
        if (needsSignIn && row.canConnect) {
            SheetAction(R.string.screen_stonechat_networks_sign_in_again, CompoundIcons.Restart()) {
                close()
                onConnect(row.bridgeUrl, row.loginId)
            }
        }
        if (row.canConnect && !needsSignIn && row.status !in BRIDGE_PROBLEMS) {
            val label = if (row.loginId == null) R.string.screen_stonechat_networks_connect else R.string.screen_stonechat_networks_connect_another
            SheetAction(label, CompoundIcons.Plus()) {
                close()
                onConnect(row.bridgeUrl, null)
            }
        }
        if (row.status in BRIDGE_PROBLEMS) {
            SheetAction(R.string.screen_stonechat_action_try_again, CompoundIcons.Restart()) {
                close()
                state.eventSink(NetworksListEvent.Refresh)
            }
        }
        if (row.loginId != null) {
            SheetAction(R.string.screen_stonechat_networks_disconnect, CompoundIcons.SignOut(), destructive = true) {
                state.eventSink(NetworksListEvent.AskDisconnect(row))
            }
        }
        if (row.isManual) {
            SheetAction(R.string.screen_stonechat_networks_remove_bridge, CompoundIcons.Delete(), destructive = true) {
                state.eventSink(NetworksListEvent.RemoveBridge(row))
            }
        }
    }
}

private val BRIDGE_PROBLEMS = setOf(RowStatus.UNREACHABLE, RowStatus.UNAUTHORISED, RowStatus.NOT_ALLOWED, RowStatus.BRIDGE_ERROR)

@Composable
private fun SheetAction(label: Int, icon: androidx.compose.ui.graphics.vector.ImageVector, destructive: Boolean = false, onClick: () -> Unit) {
    ListItem(
        leadingContent = ListItemContent.Icon(IconSource.Vector(icon)),
        style = if (destructive) ListItemStyle.Destructive else ListItemStyle.Default,
        onClick = onClick,
    ) {
        Text(stringResource(label))
    }
}

@Composable
private fun NetworksDialogs(state: NetworksListState) {
    val close = { state.eventSink(NetworksListEvent.CloseDialog) }
    when (val dialog = state.dialog) {
        null -> Unit
        is NetworksDialog.ConfirmDisconnect -> ConfirmationDialog(
            title = stringResource(R.string.screen_stonechat_networks_disconnect_title, dialog.row.networkName),
            content = stringResource(R.string.screen_stonechat_networks_disconnect_body, dialog.row.networkName),
            submitText = stringResource(R.string.screen_stonechat_networks_disconnect),
            destructiveSubmit = true,
            onSubmitClick = { state.eventSink(NetworksListEvent.Disconnect(dialog.row)) },
            onDismiss = close,
        )
        is NetworksDialog.EnterBridgeAddress -> key(dialog) {
            TextFieldDialog(
                title = stringResource(R.string.screen_stonechat_networks_add_bridge_title),
                content = stringResource(R.string.screen_stonechat_networks_add_bridge_body),
                value = dialog.address,
                placeholder = "https://bridge.example.org",
                supportingText = dialog.error?.let { stringResource(it.messageRes()) },
                validation = { !it.isNullOrBlank() },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                submitText = stringResource(R.string.screen_stonechat_action_continue),
                onSubmit = { state.eventSink(NetworksListEvent.SubmitBridgeAddress(it.trim())) },
                onDismissRequest = close,
            )
        }
        is NetworksDialog.ConfirmBridgeAddress -> ConfirmationDialog(
            title = stringResource(R.string.screen_stonechat_networks_add_bridge_confirm_title),
            content = stringResource(R.string.screen_stonechat_networks_add_bridge_confirm_body, dialog.bridgeUrl),
            submitText = stringResource(R.string.screen_stonechat_networks_add_bridge_confirm_action),
            onSubmitClick = { state.eventSink(NetworksListEvent.ConfirmBridgeAddress(dialog.bridgeUrl)) },
            onDismiss = close,
        )
        NetworksDialog.Working -> ProgressDialog()
        is NetworksDialog.Error -> ErrorDialog(
            content = stringResource(dialog.kind.messageRes()),
            onSubmit = close,
        )
    }
}

private fun AddressError.messageRes() = when (this) {
    AddressError.NOT_HTTPS_URL -> R.string.screen_stonechat_networks_add_bridge_error_https
    AddressError.ALREADY_LISTED -> R.string.screen_stonechat_networks_add_bridge_error_listed
    AddressError.TOO_MANY -> R.string.screen_stonechat_networks_add_bridge_error_too_many
}

private fun NetworksError.messageRes() = when (this) {
    NetworksError.CANNOT_REACH -> R.string.screen_stonechat_error_cannot_reach
    NetworksError.SIGN_IN_REFUSED -> R.string.screen_stonechat_error_sign_in_refused
    NetworksError.NOT_ALLOWED -> R.string.screen_stonechat_error_not_allowed
    NetworksError.NOT_A_BRIDGE -> R.string.screen_stonechat_networks_add_bridge_error_not_bridge
    NetworksError.OTHER_HOMESERVER -> R.string.screen_stonechat_networks_add_bridge_error_other_server
    NetworksError.DISCONNECT_FAILED -> R.string.screen_stonechat_networks_disconnect_failed
    NetworksError.UNKNOWN -> R.string.screen_stonechat_error_unknown
}

@Composable
private fun Loading() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator()
    }
}

@Composable
private fun Empty(title: String, body: String, action: @Composable () -> Unit = {}) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = title, style = ElementTheme.typography.fontBodyLgMedium, textAlign = TextAlign.Center)
        Text(text = body, style = ElementTheme.typography.fontBodyMdRegular, color = ElementTheme.colors.textSecondary, textAlign = TextAlign.Center)
        action()
    }
}

@Composable
private fun Footer(onAddBridge: () -> Unit) {
    Column(modifier = Modifier.padding(top = 16.dp, bottom = 24.dp)) {
        Text(
            text = stringResource(R.string.screen_stonechat_networks_missing),
            style = ElementTheme.typography.fontBodySmRegular,
            color = ElementTheme.colors.textSecondary,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        TextButton(
            text = stringResource(R.string.screen_stonechat_networks_add_bridge),
            size = ButtonSize.Medium,
            onClick = onAddBridge,
            modifier = Modifier
                .padding(start = 4.dp)
                .stonechatTestTag(NetworksListTestTags.ADD_BRIDGE),
        )
    }
}

@PreviewsDayNight
@Composable
internal fun NetworksListViewPreview(@PreviewParameter(NetworksListStateProvider::class) state: NetworksListState) = ElementPreview {
    NetworksListView(
        state = state,
        onBackClick = {},
        onConnect = { _, _ -> },
    )
}
