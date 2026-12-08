/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.api

import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.coroutines.flow.StateFlow

/**
 * Which network each room belongs to, over every source (M7). The one answer the inbox, and later the favourites, the
 * search and the chat title, ask. Sources, strongest first: the user's manual tag, the bridge's space tree (from
 * [BridgeRegistry]), the room's bridge info read from the homeserver, nothing (a plain Matrix chat).
 *
 * Nothing starts by itself: saved data is loaded when it is created, and the homeserver is asked only through [resolve].
 */
interface RoomOrigins {
    /** Every room with a known network, from every source, the manual tag winning. A room tagged "none" is absent. */
    val badges: StateFlow<Map<RoomId, NetworkBadge>>

    /**
     * The networks for the chips and the tag picker: the registry's networks with a login, then the networks found by
     * bridge info or a manual tag that have at least one room.
     */
    val networks: StateFlow<List<NetworkBadge>>

    /** Where a room's badge came from, or null when it has none. */
    fun sourceOf(roomId: RoomId): OriginSource?

    /**
     * The user's tag on a room, or null when there is none (automatic). Added to the brief's interface for the long-press
     * sheet, which shows "None" as the user's choice and needs to tell it from a room nothing was found for.
     */
    fun manualTagOf(roomId: RoomId): ManualTag?

    /** The rooms of one network over all sources. */
    fun roomsOf(networkId: String): Set<RoomId>

    /**
     * Ask about rooms the inbox is showing, nearest first. Cheap to call often: rooms already labelled and rooms checked
     * recently are skipped, and a new call replaces the rooms still waiting from the last one.
     */
    fun resolve(roomIds: Collection<RoomId>)

    /** The user's tag: a network, or "none" to hide a wrong detected badge. */
    suspend fun setManual(roomId: RoomId, tag: ManualTag)

    /** Forget the manual tag and the cached bridge info, and ask again. */
    suspend fun detectAgain(roomId: RoomId)
}

enum class OriginSource {
    /** The user tagged the room. */
    MANUAL,

    /** The room is in the bridge's own space (the login's personal space). Chats in deeper spaces get [BRIDGE_INFO]. */
    TREE,

    /** The room's bridge info, sent by the network's bot on the user's own server. */
    BRIDGE_INFO,
}

/** The user's own tag on a room. */
sealed interface ManualTag {
    /** The room belongs to this network. */
    data class Network(val networkId: String) : ManualTag

    /** The room is a plain Matrix chat, whatever was detected. */
    data object None : ManualTag
}
