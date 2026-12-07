/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.registry

import ca.gureet.stonechat.features.networks.api.BridgeReachability
import ca.gureet.stonechat.features.networks.api.DiscoveryOutcome
import ca.gureet.stonechat.features.networks.impl.client.BridgeError
import ca.gureet.stonechat.features.networks.impl.client.BridgeResult
import ca.gureet.stonechat.features.networks.impl.discovery.DiscoveryResult
import ca.gureet.stonechat.features.networks.impl.persist.SmallJsonFile
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** M4: chats the user leaves stay left (owner decision), membership-only passes, and bridges added by hand. */
@OptIn(ExperimentalCoroutinesApi::class)
class DefaultBridgeRegistryLeftRoomsTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val directory = FakeBridgeDirectory()
    private val gateway = FakeBridgeRoomGateway()

    private fun TestScope.aMemory() = LeftRoomMemory(
        SmallJsonFile(File(temporaryFolder.root, LEFT_ROOMS_FILE_NAME), LeftRoomsFileDto.serializer(), StandardTestDispatcher(testScheduler)),
    )

    private fun TestScope.createRegistry(leftRooms: LeftRoomMemory? = aMemory()) = DefaultBridgeRegistry(
        directory = directory,
        gateway = gateway,
        store = null,
        scope = backgroundScope,
        config = RegistryConfig(pauseBetweenBatchesMs = 10, saveDelayMs = 100),
        leftRooms = leftRooms,
    )

    private suspend fun TestScope.withJoinedSpaceListing(vararg rooms: Int) {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        gateway.memberships[A_SPACE_ID] = RoomMembership.JOINED
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, rooms.map { room(it) })))
        runCurrent()
    }

    @Test
    fun `an invite to a chat the user declined is not accepted`() = runTest {
        val memory = aMemory()
        val registry = createRegistry(memory)
        withJoinedSpaceListing(1, 2)
        gateway.memberships[room(1)] = RoomMembership.INVITED
        gateway.memberships[room(2)] = RoomMembership.INVITED
        memory.rememberLeft(listOf(room(1)))
        val result = registry.refresh()
        assertThat(gateway.joinCalls).containsExactly(room(2))
        assertThat(result.invitesRemaining).isEqualTo(0)
    }

    @Test
    fun `a chat seen as left is remembered, and a later invite to it is not accepted`() = runTest {
        val memory = aMemory()
        val registry = createRegistry(memory)
        withJoinedSpaceListing(1)
        gateway.memberships[room(1)] = RoomMembership.LEFT
        registry.refresh()
        assertThat(memory.isLeft(room(1))).isTrue()

        gateway.memberships[room(1)] = RoomMembership.INVITED
        registry.refresh()
        assertThat(gateway.joinCalls).isEmpty()
    }

    @Test
    fun `a chat that was joined and is invited again was left elsewhere, and stays left`() = runTest {
        val memory = aMemory()
        val registry = createRegistry(memory)
        withJoinedSpaceListing(1)
        gateway.memberships[room(1)] = RoomMembership.JOINED
        registry.refresh()
        assertThat(memory.wasJoined(room(1))).isTrue()

        // Left on another device; the bridge invites the user again.
        gateway.memberships[room(1)] = RoomMembership.INVITED
        val result = registry.refresh()
        assertThat(gateway.joinCalls).isEmpty()
        assertThat(memory.isLeft(room(1))).isTrue()
        assertThat(result.needsAnotherRefresh).isFalse()
    }

    @Test
    fun `a space the user left stays left when the bridge invites again`() = runTest {
        val memory = aMemory()
        val registry = createRegistry(memory)
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        gateway.memberships[A_SPACE_ID] = RoomMembership.LEFT
        registry.refresh()
        assertThat(memory.isLeft(A_SPACE_ID)).isTrue()

        gateway.memberships[A_SPACE_ID] = RoomMembership.INVITED
        val result = registry.refresh()
        assertThat(gateway.joinCalls).isEmpty()
        assertThat(result.spacesPending).isEqualTo(0)
    }

    @Test
    fun `a space joined before and invited again is not joined`() = runTest {
        val memory = aMemory()
        memory.rememberJoined(listOf(A_SPACE_ID))
        val registry = createRegistry(memory)
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        gateway.memberships[A_SPACE_ID] = RoomMembership.INVITED
        registry.refresh()
        assertThat(gateway.joinCalls).isEmpty()
        assertThat(memory.isLeft(A_SPACE_ID)).isTrue()
    }

    @Test
    fun `left rooms are remembered across restarts`() = runTest {
        aMemory().rememberLeft(listOf(room(1)))
        val registry = createRegistry(aMemory())
        withJoinedSpaceListing(1)
        gateway.memberships[room(1)] = RoomMembership.INVITED
        registry.refresh()
        assertThat(gateway.joinCalls).isEmpty()
    }

    @Test
    fun `a membership pass reuses this run's bridges and does not ask the homeserver again`() = runTest {
        val registry = createRegistry()
        withJoinedSpaceListing(1)
        registry.refresh()
        assertThat(directory.discoverCalls).isEqualTo(1)
        assertThat(directory.whoamiCalls).hasSize(1)

        // A new chat appears in the space.
        gateway.memberships[room(1)] = RoomMembership.INVITED
        val result = registry.refreshMemberships()
        assertThat(directory.discoverCalls).isEqualTo(1)
        assertThat(directory.whoamiCalls).hasSize(1)
        assertThat(gateway.joinCalls).containsExactly(room(1))
        assertThat(result.invitesAccepted).isEqualTo(1)
        assertThat(result.discovery).isEqualTo(DiscoveryOutcome.FOUND)
    }

    @Test
    fun `a membership pass before any refresh does a full refresh`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        gateway.memberships[A_SPACE_ID] = RoomMembership.INVITED
        val result = createRegistry().refreshMemberships()
        assertThat(directory.discoverCalls).isEqualTo(1)
        assertThat(result.spacesJoined).isEqualTo(1)
    }

    @Test
    fun `a membership pass uses no bridge that failed whoami`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Failure(BridgeError.Unauthorised)
        gateway.memberships[A_SPACE_ID] = RoomMembership.INVITED
        val registry = createRegistry()
        registry.refresh()
        val result = registry.refreshMemberships()
        assertThat(gateway.joinCalls).isEmpty()
        assertThat(result.reachableBridgeCount).isEqualTo(0)
    }

    @Test
    fun `when the homeserver cannot be asked, only the bridges added by hand are asked`() = runTest {
        val manual = "https://bridges.example.org/telegram"
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        directory.whoamiResults[manual] = BridgeResult.Success(aWhoami(networkId = "telegram", name = "Telegram", logins = emptyList()))
        gateway.memberships[A_SPACE_ID] = RoomMembership.JOINED
        val registry = createRegistry()
        registry.refresh()
        assertThat(directory.whoamiCalls).containsExactly(A_BRIDGE_URL)

        directory.discoverResult = DiscoveryResult.CouldNotAsk
        directory.manualUrls = listOf(manual)
        val result = registry.refresh()
        assertThat(directory.whoamiCalls).containsExactly(A_BRIDGE_URL, manual).inOrder()
        assertThat(result.discovery).isEqualTo(DiscoveryOutcome.COULD_NOT_ASK)
        // The published bridge keeps its known data and stays trusted for this run.
        assertThat(registry.networks.value.map { it.bridgeUrl }).containsExactly(A_BRIDGE_URL, manual).inOrder()
        assertThat(registry.networks.value.first().reachability).isEqualTo(BridgeReachability.REACHABLE)
        assertThat(result.reachableBridgeCount).isEqualTo(2)
    }

    @Test
    fun `without left-room memory the registry behaves as before`() = runTest {
        val registry = createRegistry(leftRooms = null)
        withJoinedSpaceListing(1)
        gateway.memberships[room(1)] = RoomMembership.INVITED
        registry.refresh()
        assertThat(gateway.joinCalls).containsExactly(room(1))
    }
}
