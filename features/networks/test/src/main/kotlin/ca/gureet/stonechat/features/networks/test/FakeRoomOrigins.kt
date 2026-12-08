/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.test

import ca.gureet.stonechat.features.networks.api.ManualTag
import ca.gureet.stonechat.features.networks.api.NetworkBadge
import ca.gureet.stonechat.features.networks.api.OriginSource
import ca.gureet.stonechat.features.networks.api.RoomOrigins
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.coroutines.flow.MutableStateFlow

class FakeRoomOrigins(
    badges: Map<RoomId, NetworkBadge> = emptyMap(),
    networks: List<NetworkBadge> = emptyList(),
    val sources: MutableMap<RoomId, OriginSource> = mutableMapOf(),
    val manualTags: MutableMap<RoomId, ManualTag> = mutableMapOf(),
) : RoomOrigins {
    override val badges = MutableStateFlow(badges)
    override val networks = MutableStateFlow(networks)

    /** Every call to [resolve], in order. */
    val resolveCalls = mutableListOf<List<RoomId>>()
    val setManualCalls = mutableListOf<Pair<RoomId, ManualTag>>()
    val detectAgainCalls = mutableListOf<RoomId>()

    override fun sourceOf(roomId: RoomId): OriginSource? = sources[roomId]

    override fun manualTagOf(roomId: RoomId): ManualTag? = manualTags[roomId]

    override fun roomsOf(networkId: String): Set<RoomId> = badges.value.filterValues { it.networkId == networkId }.keys

    override fun resolve(roomIds: Collection<RoomId>) {
        resolveCalls += roomIds.toList()
    }

    override suspend fun setManual(roomId: RoomId, tag: ManualTag) {
        setManualCalls += roomId to tag
        manualTags[roomId] = tag
    }

    override suspend fun detectAgain(roomId: RoomId) {
        detectAgainCalls += roomId
        manualTags.remove(roomId)
    }
}
