/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.api

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.coroutines.flow.StateFlow

/**
 * Knows the bridges (networks) on the user's own homeserver, and which room belongs to which network.
 *
 * Nothing starts by itself: data is loaded from the last saved state when the registry is created,
 * and refreshed only when [refresh] is called.
 */
interface BridgeRegistry {
    /** One entry per bridge the homeserver publishes, including bridges with no login yet. */
    val networks: StateFlow<List<Network>>

    /** Rooms to hide from the inbox: the bridges' management rooms. */
    val hiddenRoomIds: StateFlow<Set<RoomId>>

    /** The bridges' bot users. See [isBridgeBotRoom]. */
    val botUserIds: StateFlow<Set<UserId>>

    /** Every room known to belong to a network, with its badge. [networkFor] reads the same map. */
    val roomBadges: StateFlow<Map<RoomId, NetworkBadge>>

    /** The badge for a room, or null for a room outside every bridge space. A map lookup. */
    fun networkFor(roomId: RoomId): NetworkBadge?

    /** The rooms of one network, over all its logins. */
    fun roomsOf(networkId: String): List<RoomId>

    /**
     * Ask the bridges again, join the bridges' spaces and accept invites to their chats.
     * Only one refresh runs at a time: a second call waits for the running one. Never throws,
     * except [kotlinx.coroutines.CancellationException] when the caller is cancelled.
     */
    suspend fun refresh(): RefreshResult

    /**
     * Join the bridges' spaces and accept invites to their chats again, without asking the homeserver and the bridges.
     * Uses the bridges that answered in the last [refresh] of this run, and runs a full [refresh] when there was none.
     * Same rules as [refresh]: one at a time, never throws except on cancellation.
     */
    suspend fun refreshMemberships(): RefreshResult

    /** Stop a running refresh, for example a long backlog of invites. Known data is kept. */
    fun cancelRefresh()
}

/**
 * True for a direct room whose only other member is one of the bridges' bots.
 * The inbox hides those rooms, like the management rooms in [BridgeRegistry.hiddenRoomIds].
 */
fun isBridgeBotRoom(
    isDirect: Boolean,
    otherMemberIds: Collection<UserId>,
    botUserIds: Set<UserId>,
): Boolean {
    if (!isDirect) return false
    val others = otherMemberIds.toSet()
    return others.size == 1 && others.first() in botUserIds
}
