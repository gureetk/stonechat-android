/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.test

import ca.gureet.stonechat.features.networks.api.BridgeReachability
import ca.gureet.stonechat.features.networks.api.BridgeRegistry
import ca.gureet.stonechat.features.networks.api.DiscoveryOutcome
import ca.gureet.stonechat.features.networks.api.LocalizedText
import ca.gureet.stonechat.features.networks.api.LoginState
import ca.gureet.stonechat.features.networks.api.Network
import ca.gureet.stonechat.features.networks.api.NetworkBadge
import ca.gureet.stonechat.features.networks.api.NetworkLogin
import ca.gureet.stonechat.features.networks.api.NetworkLoginFlow
import ca.gureet.stonechat.features.networks.api.RefreshResult
import ca.gureet.stonechat.features.networks.api.RemoteProfile
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.coroutines.flow.MutableStateFlow

/** A [BridgeRegistry] with settable state, for previews and tests. */
class FakeBridgeRegistry(
    networks: List<Network> = emptyList(),
    hiddenRoomIds: Set<RoomId> = emptySet(),
    botUserIds: Set<UserId> = emptySet(),
    roomBadges: Map<RoomId, NetworkBadge> = emptyMap(),
    var refreshResult: suspend () -> RefreshResult = { RefreshResult(discovery = DiscoveryOutcome.FOUND, bridgeCount = networks.size) },
) : BridgeRegistry {
    override val networks = MutableStateFlow(networks)
    override val hiddenRoomIds = MutableStateFlow(hiddenRoomIds)
    override val botUserIds = MutableStateFlow(botUserIds)
    override val roomBadges = MutableStateFlow(roomBadges)

    var refreshCount = 0
        private set
    var cancelCount = 0
        private set

    override fun networkFor(roomId: RoomId): NetworkBadge? = roomBadges.value[roomId]

    override fun roomsOf(networkId: String): List<RoomId> =
        roomBadges.value.filterValues { it.networkId == networkId }.keys.toList()

    override suspend fun refresh(): RefreshResult {
        refreshCount++
        return refreshResult()
    }

    var membershipRefreshCount = 0
        private set

    override suspend fun refreshMemberships(): RefreshResult {
        membershipRefreshCount++
        return refreshResult()
    }

    override fun cancelRefresh() {
        cancelCount++
    }
}

fun aNetworkLogin(
    id: String = "login-1",
    name: String = "Test login",
    state: LoginState = LoginState.Connected,
    spaceRoomId: RoomId? = RoomId("!space:example.org"),
) = NetworkLogin(
    id = id,
    name = name,
    profile = RemoteProfile(name = name),
    state = state,
    stateMessage = null,
    spaceRoomId = spaceRoomId,
)

fun aNetworkLoginFlow(
    id: String = "qr",
    name: String = "QR code",
    isSupported: Boolean = true,
) = NetworkLoginFlow(
    id = id,
    name = LocalizedText(name),
    description = null,
    requiredCapabilities = emptyList(),
    isSupported = isSupported,
)

fun aNetwork(
    bridgeUrl: String = "https://bridges.example.org/whatsapp",
    networkId: String = "whatsapp",
    name: String = "WhatsApp",
    logins: List<NetworkLogin> = listOf(aNetworkLogin()),
    loginFlows: List<NetworkLoginFlow> = listOf(aNetworkLoginFlow()),
    reachability: BridgeReachability = BridgeReachability.REACHABLE,
    botUserId: UserId? = UserId("@whatsappbot:example.org"),
    managementRoomId: RoomId? = null,
) = Network(
    bridgeUrl = bridgeUrl,
    networkId = networkId,
    name = name,
    iconMxcUrl = null,
    networkUrl = null,
    botUserId = botUserId,
    commandPrefix = null,
    managementRoomId = managementRoomId,
    loginFlows = loginFlows,
    logins = logins,
    reachability = reachability,
)
