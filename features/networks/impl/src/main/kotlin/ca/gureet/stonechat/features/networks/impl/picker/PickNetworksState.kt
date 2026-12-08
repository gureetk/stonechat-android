/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.picker

import ca.gureet.stonechat.features.networks.api.Network
import ca.gureet.stonechat.features.networks.impl.list.EmptyReason
import ca.gureet.stonechat.features.networks.impl.list.NetworkSections
import ca.gureet.stonechat.features.networks.impl.list.RowStatus
import kotlinx.collections.immutable.ImmutableList

data class PickNetworksState(
    val tiles: ImmutableList<NetworkTile>,
    val isRefreshing: Boolean,
    /** What to show when the server lists no network at all. */
    val emptyReason: EmptyReason?,
    val eventSink: (PickNetworksEvent) -> Unit,
) {
    /** True once any network is connected: the footer button turns from "Skip for now" to "Done". */
    val anyConnected: Boolean get() = tiles.any { it.status == TileStatus.CONNECTED }
}

/** One round tile: a bridge, with the account state the tile needs. */
data class NetworkTile(
    val bridgeUrl: String,
    val networkId: String,
    val name: String,
    val iconMxcUrl: String?,
    val status: TileStatus,
    /** For [TileStatus.NEEDS_ATTENTION]: the login to sign in again. Can be a phone number, so never logged. */
    val reconnectLoginId: String?,
) {
    override fun toString() = "NetworkTile(networkId=$networkId, status=$status, reconnectLoginId=<redacted>)"
}

enum class TileStatus {
    /** Nothing connected yet and the bridge offers a way to sign in that Stonechat supports. */
    AVAILABLE,
    CONNECTED,

    /** Signed out, or the bridge reports a problem for the login. A tap signs in again. */
    NEEDS_ATTENTION,

    /** The bridge cannot be reached or refuses the user, or offers no sign-in Stonechat supports. Shown dimmed. */
    UNAVAILABLE,
}

sealed interface PickNetworksEvent {
    data object Retry : PickNetworksEvent
}

private val BRIDGE_PROBLEMS = setOf(RowStatus.UNREACHABLE, RowStatus.UNAUTHORISED, RowStatus.NOT_ALLOWED, RowStatus.BRIDGE_ERROR)

/**
 * One tile per bridge, in the registry's order so that tiles do not move when a network connects.
 * A bridge with a connected login is connected, whatever its other logins do.
 */
internal fun pickerTiles(networks: List<Network>, sections: NetworkSections): List<NetworkTile> {
    val connected = sections.connected.map { it.bridgeUrl }.toSet()
    val attention = sections.needsAttention.groupBy { it.bridgeUrl }
    return networks.map { network ->
        val canSignIn = network.loginFlows.any { it.isSupported }
        val attentionRows = attention[network.bridgeUrl].orEmpty()
        val reconnectRow = attentionRows.firstOrNull { it.loginId != null && it.status !in BRIDGE_PROBLEMS }
        val status = when {
            network.bridgeUrl in connected -> TileStatus.CONNECTED
            attentionRows.any { it.status in BRIDGE_PROBLEMS } || !canSignIn -> TileStatus.UNAVAILABLE
            reconnectRow != null -> TileStatus.NEEDS_ATTENTION
            else -> TileStatus.AVAILABLE
        }
        NetworkTile(
            bridgeUrl = network.bridgeUrl,
            networkId = network.networkId,
            name = network.name,
            iconMxcUrl = network.iconMxcUrl,
            status = status,
            reconnectLoginId = reconnectRow?.loginId.takeIf { status == TileStatus.NEEDS_ATTENTION },
        )
    }
}
