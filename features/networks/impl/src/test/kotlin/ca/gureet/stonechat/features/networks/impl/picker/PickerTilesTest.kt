/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.picker

import ca.gureet.stonechat.features.networks.api.BridgeReachability
import ca.gureet.stonechat.features.networks.api.LoginState
import ca.gureet.stonechat.features.networks.impl.list.networkSections
import ca.gureet.stonechat.features.networks.test.aNetwork
import ca.gureet.stonechat.features.networks.test.aNetworkLogin
import ca.gureet.stonechat.features.networks.test.aNetworkLoginFlow
import com.google.common.truth.Truth.assertThat
import org.junit.Test

private const val WHATSAPP = "https://bridges.example.org/whatsapp"
private const val SIGNAL = "https://bridges.example.org/signal"
private const val TELEGRAM = "https://bridges.example.org/telegram"

class PickerTilesTest {
    private fun tiles(vararg networks: ca.gureet.stonechat.features.networks.api.Network) =
        networks.toList().let { list -> pickerTiles(list, networkSections(list, emptySet())) }

    @Test
    fun `a bridge with no login is available, one with a connected login is connected`() {
        val result = tiles(
            aNetwork(bridgeUrl = WHATSAPP),
            aNetwork(bridgeUrl = SIGNAL, networkId = "signal", name = "Signal", logins = emptyList()),
        )
        assertThat(result.map { it.name to it.status }).containsExactly(
            "WhatsApp" to TileStatus.CONNECTED,
            "Signal" to TileStatus.AVAILABLE,
        ).inOrder()
    }

    @Test
    fun `tiles keep the order of the networks, so they do not move when one connects`() {
        val before = tiles(
            aNetwork(bridgeUrl = WHATSAPP, logins = emptyList()),
            aNetwork(bridgeUrl = SIGNAL, networkId = "signal", name = "Signal", logins = emptyList()),
        )
        val after = tiles(
            aNetwork(bridgeUrl = WHATSAPP),
            aNetwork(bridgeUrl = SIGNAL, networkId = "signal", name = "Signal", logins = emptyList()),
        )
        assertThat(before.map { it.bridgeUrl }).isEqualTo(after.map { it.bridgeUrl })
    }

    @Test
    fun `a signed-out login needs attention and carries its login for reconnecting`() {
        val tile = tiles(aNetwork(logins = listOf(aNetworkLogin(id = "login-9", state = LoginState.BadCredentials)))).single()
        assertThat(tile.status).isEqualTo(TileStatus.NEEDS_ATTENTION)
        assertThat(tile.reconnectLoginId).isEqualTo("login-9")
    }

    @Test
    fun `a connected login wins over a signed-out one on the same bridge`() {
        val tile = tiles(
            aNetwork(
                logins = listOf(
                    aNetworkLogin(id = "a", state = LoginState.BadCredentials),
                    aNetworkLogin(id = "b", state = LoginState.Connected),
                )
            )
        ).single()
        assertThat(tile.status).isEqualTo(TileStatus.CONNECTED)
        assertThat(tile.reconnectLoginId).isNull()
    }

    @Test
    fun `a bridge that cannot be reached or refuses the user is unavailable`() {
        val result = tiles(
            aNetwork(bridgeUrl = WHATSAPP, logins = emptyList(), reachability = BridgeReachability.UNREACHABLE),
            aNetwork(bridgeUrl = SIGNAL, networkId = "signal", logins = emptyList(), reachability = BridgeReachability.UNAUTHORISED),
            aNetwork(bridgeUrl = TELEGRAM, networkId = "telegram", logins = emptyList(), reachability = BridgeReachability.NOT_ALLOWED),
        )
        assertThat(result.map { it.status }).containsExactly(TileStatus.UNAVAILABLE, TileStatus.UNAVAILABLE, TileStatus.UNAVAILABLE)
    }

    @Test
    fun `a bridge with no sign-in Stonechat supports is unavailable`() {
        val tile = tiles(aNetwork(logins = emptyList(), loginFlows = listOf(aNetworkLoginFlow(isSupported = false)))).single()
        assertThat(tile.status).isEqualTo(TileStatus.UNAVAILABLE)
    }

    @Test
    fun `a tile's text form leaves the login out`() {
        val tile = tiles(aNetwork(logins = listOf(aNetworkLogin(id = "+15550100", state = LoginState.BadCredentials)))).single()
        assertThat(tile.toString()).doesNotContain("+15550100")
    }

    @Test
    fun `the footer says Done once any tile is connected`() {
        assertThat(aPickNetworksState().anyConnected).isFalse()
        assertThat(aPickNetworksState(tiles = kotlinx.collections.immutable.persistentListOf(aTile(status = TileStatus.CONNECTED))).anyConnected).isTrue()
    }
}
