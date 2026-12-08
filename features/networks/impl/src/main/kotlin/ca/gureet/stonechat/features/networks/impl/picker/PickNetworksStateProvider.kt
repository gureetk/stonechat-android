/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.picker

import androidx.compose.ui.tooling.preview.PreviewParameterProvider
import ca.gureet.stonechat.features.networks.impl.list.EmptyReason
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/**
 * Preview states: 0 nothing connected (the mockup), 1 one connected (the footer says Done), 2 a signed-out network and
 * one that cannot be reached, 3 loading, 4 no network on the server, 5 could not ask.
 */
class PickNetworksStateProvider : PreviewParameterProvider<PickNetworksState> {
    override val values: Sequence<PickNetworksState>
        get() = sequenceOf(
            aPickNetworksState(),
            aPickNetworksState(
                tiles = persistentListOf(
                    aTile("WhatsApp", TileStatus.CONNECTED),
                    aTile("Signal"),
                    aTile("Telegram"),
                    aTile("Instagram"),
                    aTile("Messenger"),
                    aTile("Google Messages"),
                ),
            ),
            aPickNetworksState(
                tiles = persistentListOf(
                    aTile("WhatsApp", TileStatus.NEEDS_ATTENTION),
                    aTile("Signal"),
                    aTile("Discord", TileStatus.UNAVAILABLE),
                ),
            ),
            aPickNetworksState(tiles = persistentListOf(), isRefreshing = true, emptyReason = EmptyReason.LOADING),
            aPickNetworksState(tiles = persistentListOf(), emptyReason = EmptyReason.NONE_PUBLISHED),
            aPickNetworksState(tiles = persistentListOf(), emptyReason = EmptyReason.COULD_NOT_ASK),
        )
}

internal fun aTile(
    name: String = "WhatsApp",
    status: TileStatus = TileStatus.AVAILABLE,
    networkId: String = name.lowercase().replace(" ", ""),
) = NetworkTile(
    bridgeUrl = "https://bridges.example.org/$networkId",
    networkId = networkId,
    name = name,
    iconMxcUrl = null,
    status = status,
    reconnectLoginId = "login-$networkId".takeIf { status == TileStatus.NEEDS_ATTENTION },
)

internal fun aPickNetworksState(
    tiles: ImmutableList<NetworkTile> = persistentListOf(
        aTile("WhatsApp"),
        aTile("Signal"),
        aTile("Telegram"),
        aTile("Instagram"),
        aTile("Messenger"),
        aTile("Google Messages"),
    ),
    isRefreshing: Boolean = false,
    emptyReason: EmptyReason? = null,
    eventSink: (PickNetworksEvent) -> Unit = {},
) = PickNetworksState(
    tiles = tiles,
    isRefreshing = isRefreshing,
    emptyReason = emptyReason,
    eventSink = eventSink,
)
