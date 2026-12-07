/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.list

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

class NetworksListStateProvider : PreviewParameterProvider<NetworksListState> {
    override val values: Sequence<NetworksListState>
        get() = sequenceOf(
            aNetworksListState(),
            aNetworksListState(connected = persistentListOf(), needsAttention = persistentListOf(), isRefreshing = true),
            aNetworksListState(
                connected = persistentListOf(),
                needsAttention = persistentListOf(),
                available = persistentListOf(),
                emptyReason = EmptyReason.NONE_PUBLISHED,
            ),
            aNetworksListState(
                connected = persistentListOf(),
                needsAttention = persistentListOf(),
                available = persistentListOf(),
                emptyReason = EmptyReason.COULD_NOT_ASK,
            ),
            aNetworksListState(isRefreshing = true),
        )
}

internal fun aNetworkRow(
    name: String = "WhatsApp",
    networkId: String = name.lowercase(),
    loginId: String? = "login-$networkId",
    accountName: String? = "+1 555 0100",
    status: RowStatus = RowStatus.CONNECTED,
    canConnect: Boolean = true,
    isManual: Boolean = false,
) = NetworkRow(
    bridgeUrl = "https://bridges.example.org/$networkId",
    networkId = networkId,
    networkName = name,
    iconMxcUrl = null,
    loginId = loginId,
    accountName = accountName,
    status = status,
    canConnect = canConnect,
    isManual = isManual,
)

internal fun aNetworksListState(
    connected: ImmutableList<NetworkRow> = persistentListOf(
        aNetworkRow(),
        aNetworkRow(name = "Signal", accountName = "+1 555 0100", status = RowStatus.RECONNECTING),
    ),
    needsAttention: ImmutableList<NetworkRow> = persistentListOf(
        aNetworkRow(name = "Telegram", accountName = "@alex", status = RowStatus.SIGNED_OUT),
        aNetworkRow(name = "Discord", loginId = null, accountName = null, status = RowStatus.UNREACHABLE),
    ),
    available: ImmutableList<NetworkRow> = persistentListOf(
        aNetworkRow(name = "Messenger", loginId = null, accountName = null, status = RowStatus.NOT_CONNECTED),
        aNetworkRow(name = "Google Messages", loginId = null, accountName = null, status = RowStatus.NOT_CONNECTED, isManual = true),
    ),
    isRefreshing: Boolean = false,
    emptyReason: EmptyReason? = null,
    selectedRow: NetworkRow? = null,
    dialog: NetworksDialog? = null,
    eventSink: (NetworksListEvent) -> Unit = {},
) = NetworksListState(
    connected = connected,
    needsAttention = needsAttention,
    available = available,
    isRefreshing = isRefreshing,
    emptyReason = emptyReason,
    selectedRow = selectedRow,
    dialog = dialog,
    eventSink = eventSink,
)
