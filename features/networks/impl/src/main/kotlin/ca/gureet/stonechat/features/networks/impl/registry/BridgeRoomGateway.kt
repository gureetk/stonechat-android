/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.registry

import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.coroutines.flow.Flow

/**
 * The registry's only window on the Matrix SDK: the calls it needs.
 *
 * In the app this is [ca.gureet.stonechat.features.networks.impl.sdk.SdkBridgeRoomGateway], over `MatrixClient`.
 * The rig tests implement it over the Matrix HTTP API. If the SDK's space filters turn out not to be enough,
 * the room lists can come from elsewhere by changing only this.
 */
internal interface BridgeRoomGateway {
    /** The joined spaces the SDK knows, each with the rooms under it. May start empty. */
    val spaceFilters: Flow<List<SpaceRooms>>

    /** The user's membership of a room, or null when the client has no info on the room yet. */
    suspend fun membership(roomId: RoomId): RoomMembership?

    /** Every room the user has joined, or null when that could not be read. */
    suspend fun joinedRoomIds(): Set<RoomId>?

    /** Who invited the user to a room they are invited to, or null when that is not known. */
    suspend fun inviter(roomId: RoomId): UserId?

    /** Joins a room the user is invited to. Joining a room twice must be harmless. */
    suspend fun join(roomId: RoomId): JoinOutcome

    /**
     * M7: the room's creators (the `m.room.create` sender, and in room version 12 its additional creators), or null when
     * the client has no info on the room or does not know them yet. An empty set is read as unknown too.
     */
    suspend fun creators(roomId: RoomId): Set<UserId>?

    /** M7: whether the room is a space, or null when the client has no info on the room. */
    suspend fun isSpace(roomId: RoomId): Boolean?

    /**
     * M7: [isSpace], [creators] and [membership] together, or null when the client has no info on the room. The app
     * reads them from one room info; this default asks three times.
     */
    suspend fun roomFacts(roomId: RoomId): RoomFacts? {
        val isSpace = isSpace(roomId) ?: return null
        return RoomFacts(isSpace = isSpace, creators = creators(roomId), membership = membership(roomId))
    }
}

/** What the walk needs to know of a room. [creators] as [BridgeRoomGateway.creators] gives them. */
internal data class RoomFacts(
    val isSpace: Boolean,
    val creators: Set<UserId>?,
    val membership: RoomMembership?,
)

internal data class SpaceRooms(
    val spaceId: RoomId,
    val descendants: List<RoomId>,
)

internal enum class RoomMembership { INVITED, JOINED, LEFT, KNOCKED, BANNED }

internal sealed interface JoinOutcome {
    /** Joined, and the client already lists the room as joined. */
    data object Joined : JoinOutcome

    /** The server accepted the join, but the client did not list the room as joined within its wait. */
    data object JoinedNotSeenYet : JoinOutcome

    /** `M_LIMIT_EXCEEDED`. Wait [retryAfterMs] (or a default) and try again. */
    data class RateLimited(val retryAfterMs: Long?) : JoinOutcome

    data object Failed : JoinOutcome
}
