/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.sdk

import app.cash.turbine.test
import ca.gureet.stonechat.features.networks.impl.registry.JoinOutcome
import ca.gureet.stonechat.features.networks.impl.registry.RoomFacts
import ca.gureet.stonechat.features.networks.impl.registry.RoomMembership
import ca.gureet.stonechat.features.networks.impl.registry.SpaceRooms
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.exception.ClientException
import io.element.android.libraries.matrix.api.exception.ErrorKind
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.spaces.SpaceServiceFilter
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.room.aRoomInfo
import io.element.android.libraries.matrix.test.room.aRoomMember
import io.element.android.libraries.matrix.test.spaces.FakeSpaceService
import io.element.android.libraries.previewutils.room.aSpaceRoom
import kotlinx.coroutines.test.runTest
import org.junit.Test

class SdkBridgeRoomGatewayTest {
    private val spaceId = RoomId("!space:example.org")
    private val roomId = RoomId("!room:example.org")

    @Test
    fun `space filters are mapped, whatever their level`() = runTest {
        val spaceService = FakeSpaceService()
        val gateway = SdkBridgeRoomGateway(FakeMatrixClient(spaceService = spaceService))
        gateway.spaceFilters.test {
            spaceService.emitSpaceFilters(
                listOf(
                    SpaceServiceFilter(spaceRoom = aSpaceRoom(roomId = spaceId), level = 1, descendants = listOf(roomId)),
                )
            )
            assertThat(awaitItem()).containsExactly(SpaceRooms(spaceId, listOf(roomId)))
            spaceService.emitSpaceFilters(emptyList())
            assertThat(awaitItem()).isEmpty()
        }
    }

    @Test
    fun `membership comes from the room info, and is null without one`() = runTest {
        val client = FakeMatrixClient()
        val gateway = SdkBridgeRoomGateway(client)
        assertThat(gateway.membership(roomId)).isNull()
        client.getRoomInfoLambda = { Result.success(aRoomInfo(id = it, currentUserMembership = CurrentUserMembership.INVITED)) }
        assertThat(gateway.membership(roomId)).isEqualTo(RoomMembership.INVITED)
        client.getRoomInfoLambda = { Result.failure(IllegalStateException("no")) }
        assertThat(gateway.membership(roomId)).isNull()
        client.getRoomInfoLambda = {
            Result.success(
                aRoomInfo(id = it, currentUserMembership = CurrentUserMembership.INVITED, inviter = aRoomMember(userId = UserId("@bot:example.org")))
            )
        }
        assertThat(gateway.inviter(roomId)).isEqualTo(UserId("@bot:example.org"))
        client.getRoomInfoLambda = { Result.success(aRoomInfo(id = it, inviter = null)) }
        assertThat(gateway.inviter(roomId)).isNull()
        assertThat(CurrentUserMembership.entries.map { it.toRoomMembership().name }).isEqualTo(CurrentUserMembership.entries.map { it.name })
    }

    @Test
    fun `creators and the space flag come from the room info, unknown when there is none or no creator`() = runTest {
        val client = FakeMatrixClient()
        val gateway = SdkBridgeRoomGateway(client)
        assertThat(gateway.creators(roomId)).isNull()
        assertThat(gateway.isSpace(roomId)).isNull()
        val bot = UserId("@bot:example.org")
        val other = UserId("@other:example.org")
        client.getRoomInfoLambda = { Result.success(aRoomInfo(id = it, roomCreators = listOf(bot, other), isSpace = true)) }
        assertThat(gateway.creators(roomId)).containsExactly(bot, other)
        assertThat(gateway.isSpace(roomId)).isTrue()
        client.getRoomInfoLambda = { Result.success(aRoomInfo(id = it, roomCreators = emptyList(), isSpace = false)) }
        assertThat(gateway.creators(roomId)).isNull()
        assertThat(gateway.isSpace(roomId)).isFalse()
        client.getRoomInfoLambda = { Result.failure(IllegalStateException("no")) }
        assertThat(gateway.creators(roomId)).isNull()
        assertThat(gateway.isSpace(roomId)).isNull()
    }

    @Test
    fun `room facts come from one room info read`() = runTest {
        val client = FakeMatrixClient()
        val gateway = SdkBridgeRoomGateway(client)
        assertThat(gateway.roomFacts(roomId)).isNull()
        val bot = UserId("@bot:example.org")
        var reads = 0
        client.getRoomInfoLambda = {
            reads++
            Result.success(aRoomInfo(id = it, roomCreators = listOf(bot), isSpace = true, currentUserMembership = CurrentUserMembership.JOINED))
        }
        assertThat(gateway.roomFacts(roomId)).isEqualTo(RoomFacts(isSpace = true, creators = setOf(bot), membership = RoomMembership.JOINED))
        assertThat(reads).isEqualTo(1)
        client.getRoomInfoLambda = { Result.success(aRoomInfo(id = it, roomCreators = emptyList(), isSpace = false)) }
        assertThat(gateway.roomFacts(roomId)?.creators).isNull()
    }

    @Test
    fun `joined rooms are passed through, and null on failure`() = runTest {
        assertThat(SdkBridgeRoomGateway(FakeMatrixClient(getJoinedRoomIdsResult = { Result.success(setOf(roomId)) })).joinedRoomIds())
            .containsExactly(roomId)
        assertThat(SdkBridgeRoomGateway(FakeMatrixClient(getJoinedRoomIdsResult = { Result.failure(IllegalStateException("no")) })).joinedRoomIds())
            .isNull()
    }

    @Test
    fun `join maps success, rate limiting and other failures`() = runTest {
        val client = FakeMatrixClient()
        val gateway = SdkBridgeRoomGateway(client)
        val joined = mutableListOf<RoomId>()
        client.joinRoomLambda = {
            joined += it
            Result.success(aRoomInfo(id = it, currentUserMembership = CurrentUserMembership.JOINED))
        }
        assertThat(gateway.join(roomId)).isEqualTo(JoinOutcome.Joined)
        assertThat(joined).containsExactly(roomId)

        // The server accepted the join, but the SDK did not list the room as joined in time.
        client.joinRoomLambda = { Result.success(null) }
        assertThat(gateway.join(roomId)).isEqualTo(JoinOutcome.JoinedNotSeenYet)

        client.joinRoomLambda = {
            Result.failure(
                ClientException.MatrixApi(
                    kind = ErrorKind.LimitExceeded(retryAfterMs = 1_500),
                    code = "M_LIMIT_EXCEEDED",
                    message = "slow down",
                    details = null,
                )
            )
        }
        assertThat(gateway.join(roomId)).isEqualTo(JoinOutcome.RateLimited(1_500))

        client.joinRoomLambda = { Result.failure(ClientException.Generic("boom", null)) }
        assertThat(gateway.join(roomId)).isEqualTo(JoinOutcome.Failed)
    }
}
