/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.registry

import ca.gureet.stonechat.features.networks.api.LocalizedText
import ca.gureet.stonechat.features.networks.api.LoginState
import ca.gureet.stonechat.features.networks.api.NetworkLogin
import ca.gureet.stonechat.features.networks.api.NetworkLoginFlow
import ca.gureet.stonechat.features.networks.api.RemoteProfile
import ca.gureet.stonechat.features.networks.impl.client.BridgeResult
import ca.gureet.stonechat.features.networks.impl.client.Whoami
import ca.gureet.stonechat.features.networks.impl.discovery.DiscoveryResult
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow

internal class FakeBridgeDirectory(
    var discoverResult: DiscoveryResult = DiscoveryResult.Found(listOf(A_BRIDGE_URL)),
    val whoamiResults: MutableMap<String, BridgeResult<Whoami>> = mutableMapOf(),
) : BridgeDirectory {
    var discoverCalls = 0
        private set
    val whoamiCalls = mutableListOf<String>()

    /** When set, discover() waits for it. */
    var discoverGate: CompletableDeferred<Unit>? = null

    override suspend fun discover(): DiscoveryResult {
        discoverCalls++
        discoverGate?.await()
        return discoverResult
    }

    /** Bridges the user added by hand. */
    var manualUrls: List<String> = emptyList()

    override suspend fun manualBridgeUrls(): List<String> = manualUrls

    /** When set, whoami() waits for it. */
    var whoamiGate: CompletableDeferred<Unit>? = null

    override suspend fun whoami(bridgeUrl: String): BridgeResult<Whoami> {
        whoamiCalls += bridgeUrl
        whoamiGate?.await()
        return whoamiResults[bridgeUrl] ?: error("no whoami for $bridgeUrl")
    }
}

internal class FakeBridgeRoomGateway : BridgeRoomGateway {
    val filters = MutableSharedFlow<List<SpaceRooms>>(replay = 1)
    override val spaceFilters = filters

    val memberships = mutableMapOf<RoomId, RoomMembership>()
    var joinedRoomIdsAvailable = true
    val joinCalls = mutableListOf<RoomId>()
    var joinBehaviour: (RoomId) -> JoinOutcome = { JoinOutcome.Joined }

    /** Who sent each invite. Rooms not listed were invited by [defaultInviter], the WhatsApp bot of [aWhoami]. */
    val inviters = mutableMapOf<RoomId, UserId?>()
    var defaultInviter: UserId? = A_BOT_USER_ID

    override suspend fun inviter(roomId: RoomId): UserId? = if (roomId in inviters) inviters[roomId] else defaultInviter

    override suspend fun membership(roomId: RoomId): RoomMembership? = memberships[roomId]

    /** Calls to joinedRoomIds(): one per membership pass that has a joined space. */
    var joinedRoomIdsCalls = 0
        private set

    override suspend fun joinedRoomIds(): Set<RoomId>? {
        joinedRoomIdsCalls++
        return if (joinedRoomIdsAvailable) memberships.filterValues { it == RoomMembership.JOINED }.keys else null
    }

    /** M7: rooms' creators and which rooms are spaces. Rooms not listed are unknown (null). */
    val creatorsOf = mutableMapOf<RoomId, Set<UserId>>()
    val spaces = mutableSetOf<RoomId>()
    val notSpaces = mutableSetOf<RoomId>()

    override suspend fun creators(roomId: RoomId): Set<UserId>? = creatorsOf[roomId]

    override suspend fun isSpace(roomId: RoomId): Boolean? = when (roomId) {
        in spaces -> true
        in notSpaces -> false
        else -> null
    }

    /** How many times each room's facts were read (the registry remembers a joined room's). */
    val roomFactsReads = mutableMapOf<RoomId, Int>()

    override suspend fun roomFacts(roomId: RoomId): RoomFacts? {
        roomFactsReads[roomId] = (roomFactsReads[roomId] ?: 0) + 1
        return super.roomFacts(roomId)
    }

    override suspend fun join(roomId: RoomId): JoinOutcome {
        joinCalls += roomId
        val outcome = joinBehaviour(roomId)
        if (outcome == JoinOutcome.Joined) memberships[roomId] = RoomMembership.JOINED
        return outcome
    }
}

internal const val A_BRIDGE_URL = "https://bridges.example.org/whatsapp"
internal const val ANOTHER_BRIDGE_URL = "https://bridges.example.org/signal"
internal val A_SPACE_ID = RoomId("!space:example.org")
internal val ANOTHER_SPACE_ID = RoomId("!space2:example.org")
internal val A_MANAGEMENT_ROOM_ID = RoomId("!management:example.org")
internal val A_BOT_USER_ID = UserId("@whatsappbot:example.org")

internal fun aLogin(
    id: String = "login-1",
    spaceRoomId: RoomId? = A_SPACE_ID,
    state: LoginState = LoginState.Connected,
) = NetworkLogin(
    id = id,
    name = "Test login",
    profile = RemoteProfile(phone = "+10000000000", name = "Test User"),
    state = state,
    stateMessage = null,
    spaceRoomId = spaceRoomId,
)

internal fun aWhoami(
    networkId: String = "whatsapp",
    name: String = "WhatsApp",
    bot: String? = "@whatsappbot:example.org",
    managementRoom: String? = null,
    logins: List<NetworkLogin> = listOf(aLogin()),
) = Whoami(
    networkId = networkId,
    networkName = name,
    networkUrl = "https://$networkId.example.org",
    networkIconMxcUrl = "mxc://example.org/$networkId",
    beeperBridgeType = networkId,
    loginFlows = listOf(
        NetworkLoginFlow(id = "qr", name = LocalizedText("QR code"), description = null, requiredCapabilities = emptyList(), isSupported = true),
    ),
    homeserver = "example.org",
    botUserId = bot,
    commandPrefix = "!$networkId",
    managementRoomId = managementRoom,
    logins = logins,
)

internal fun room(n: Int) = RoomId("!room$n:example.org")
