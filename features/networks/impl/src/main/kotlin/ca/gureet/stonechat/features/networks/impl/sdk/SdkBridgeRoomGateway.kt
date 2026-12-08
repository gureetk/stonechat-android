/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.sdk

import ca.gureet.stonechat.features.networks.impl.registry.BridgeRoomGateway
import ca.gureet.stonechat.features.networks.impl.registry.JoinOutcome
import ca.gureet.stonechat.features.networks.impl.registry.RoomFacts
import ca.gureet.stonechat.features.networks.impl.registry.RoomMembership
import ca.gureet.stonechat.features.networks.impl.registry.SpaceRooms
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.exception.ClientException
import io.element.android.libraries.matrix.api.exception.ErrorKind
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** [BridgeRoomGateway] over the Matrix SDK. The only registry code that calls the SDK. */
internal class SdkBridgeRoomGateway(
    private val matrixClient: MatrixClient,
) : BridgeRoomGateway {
    override val spaceFilters: Flow<List<SpaceRooms>> = matrixClient.spaceService.spaceFiltersFlow.map { filters ->
        filters.map { SpaceRooms(spaceId = it.spaceRoom.roomId, descendants = it.descendants) }
    }

    override suspend fun membership(roomId: RoomId): RoomMembership? {
        val info = matrixClient.getRoomInfo(roomId).getOrNull() ?: return null
        return info.currentUserMembership.toRoomMembership()
    }

    override suspend fun joinedRoomIds(): Set<RoomId>? = matrixClient.getJoinedRoomIds().getOrNull()

    override suspend fun inviter(roomId: RoomId): UserId? = matrixClient.getRoomInfo(roomId).getOrNull()?.inviter?.userId

    override suspend fun creators(roomId: RoomId): Set<UserId>? {
        val info = matrixClient.getRoomInfo(roomId).getOrNull() ?: return null
        return info.creators.toSet().takeIf { it.isNotEmpty() }
    }

    override suspend fun isSpace(roomId: RoomId): Boolean? = matrixClient.getRoomInfo(roomId).getOrNull()?.isSpace

    override suspend fun roomFacts(roomId: RoomId): RoomFacts? {
        val info = matrixClient.getRoomInfo(roomId).getOrNull() ?: return null
        return RoomFacts(
            isSpace = info.isSpace,
            creators = info.creators.toSet().takeIf { it.isNotEmpty() },
            membership = info.currentUserMembership.toRoomMembership(),
        )
    }

    override suspend fun join(roomId: RoomId): JoinOutcome {
        return matrixClient.joinRoom(roomId).fold(
            // `joinRoom` gives the room info once the SDK lists the room as joined, and null when that wait timed out.
            onSuccess = { info -> if (info?.currentUserMembership == CurrentUserMembership.JOINED) JoinOutcome.Joined else JoinOutcome.JoinedNotSeenYet },
            onFailure = { error -> error.toJoinOutcome() },
        )
    }
}

internal fun CurrentUserMembership.toRoomMembership() = when (this) {
    CurrentUserMembership.INVITED -> RoomMembership.INVITED
    CurrentUserMembership.JOINED -> RoomMembership.JOINED
    CurrentUserMembership.LEFT -> RoomMembership.LEFT
    CurrentUserMembership.KNOCKED -> RoomMembership.KNOCKED
    CurrentUserMembership.BANNED -> RoomMembership.BANNED
}

internal fun Throwable.toJoinOutcome(): JoinOutcome {
    val kind = (this as? ClientException.MatrixApi)?.kind
    return if (kind is ErrorKind.LimitExceeded) JoinOutcome.RateLimited(kind.retryAfterMs) else JoinOutcome.Failed
}
