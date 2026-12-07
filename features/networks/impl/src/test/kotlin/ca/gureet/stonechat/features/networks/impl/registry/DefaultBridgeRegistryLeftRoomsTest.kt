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
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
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
    fun `a chat the registry accepts itself is remembered as joined, so leaving it elsewhere is respected`() = runTest {
        val memory = aMemory()
        val registry = createRegistry(memory)
        withJoinedSpaceListing(1)
        gateway.memberships[room(1)] = RoomMembership.INVITED
        registry.refresh()
        assertThat(gateway.joinCalls).containsExactly(room(1))
        assertThat(memory.wasJoined(room(1))).isTrue()

        // Left on another client before any other refresh; the bridge invites the user again.
        gateway.memberships[room(1)] = RoomMembership.INVITED
        registry.refresh()
        assertThat(gateway.joinCalls).containsExactly(room(1))
        assertThat(memory.isLeft(room(1))).isTrue()
    }

    @Test
    fun `a space the registry joins itself is remembered as joined`() = runTest {
        val memory = aMemory()
        val registry = createRegistry(memory)
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        gateway.memberships[A_SPACE_ID] = RoomMembership.INVITED
        registry.refresh()
        assertThat(memory.wasJoined(A_SPACE_ID)).isTrue()
    }

    @Test
    fun `a join the client has not shown yet is not remembered, so it is not mistaken for a leave`() = runTest {
        val memory = aMemory()
        val registry = createRegistry(memory)
        withJoinedSpaceListing(1)
        gateway.memberships[room(1)] = RoomMembership.INVITED
        gateway.joinBehaviour = { JoinOutcome.JoinedNotSeenYet }
        val result = registry.refresh()
        assertThat(result.invitesAccepted).isEqualTo(1)
        assertThat(memory.wasJoined(room(1))).isFalse()

        // The client still shows the invite for a moment: the next pass joins again (harmless), it does not mark it left.
        registry.refresh()
        assertThat(gateway.joinCalls).containsExactly(room(1), room(1))
        assertThat(memory.isLeft(room(1))).isFalse()
    }

    @Test
    fun `an invite declined during a rate-limit wait is not accepted after the wait`() = runTest {
        val memory = aMemory()
        val registry = createRegistry(memory)
        withJoinedSpaceListing(1)
        gateway.memberships[room(1)] = RoomMembership.INVITED
        var attempts = 0
        gateway.joinBehaviour = { if (attempts++ == 0) JoinOutcome.RateLimited(retryAfterMs = 30_000) else JoinOutcome.Joined }
        val running = async { registry.refresh() }
        runCurrent()
        assertThat(gateway.joinCalls).containsExactly(room(1))
        // The user declines while the registry waits.
        memory.rememberLeft(listOf(room(1)))
        advanceTimeBy(31_000)
        val result = running.await()
        assertThat(gateway.joinCalls).containsExactly(room(1))
        assertThat(result.invitesAccepted).isEqualTo(0)
        assertThat(result.invitesRemaining).isEqualTo(0)
    }

    @Test
    fun `a banned chat is remembered as left`() = runTest {
        val memory = aMemory()
        val registry = createRegistry(memory)
        withJoinedSpaceListing(1)
        gateway.memberships[room(1)] = RoomMembership.BANNED
        registry.refresh()
        assertThat(memory.isLeft(room(1))).isTrue()
        assertThat(gateway.joinCalls).isEmpty()
    }

    @Test
    fun `a bridge removed by hand while the homeserver cannot be asked leaves the list at once and stays off it`() = runTest {
        val manual = "https://bridges.example.org/telegram"
        directory.discoverResult = DiscoveryResult.CouldNotAsk
        directory.manualUrls = listOf(manual)
        directory.whoamiResults[manual] = BridgeResult.Success(aWhoami(networkId = "telegram", name = "Telegram", logins = emptyList()))
        val registry = createRegistry()
        registry.refresh()
        assertThat(registry.networks.value.map { it.bridgeUrl }).containsExactly(manual)

        directory.manualUrls = emptyList()
        registry.forgetBridge(manual)
        assertThat(registry.networks.value).isEmpty()
        registry.refresh()
        assertThat(registry.networks.value).isEmpty()

        // Added again by hand: it comes back.
        directory.manualUrls = listOf(manual)
        registry.refresh()
        assertThat(registry.networks.value.map { it.bridgeUrl }).containsExactly(manual)
    }

    @Test
    fun `a refresh already running when a bridge is removed does not bring it back`() = runTest {
        val manual = "https://bridges.example.org/telegram"
        directory.discoverResult = DiscoveryResult.CouldNotAsk
        directory.manualUrls = listOf(manual)
        directory.whoamiResults[manual] = BridgeResult.Success(aWhoami(networkId = "telegram", name = "Telegram", logins = emptyList()))
        val registry = createRegistry()
        val gate = CompletableDeferred<Unit>()
        directory.whoamiGate = gate
        val running = async { registry.refresh() }
        runCurrent()
        // The refresh is asking the bridge when the user removes it.
        assertThat(directory.whoamiCalls).containsExactly(manual)
        directory.manualUrls = emptyList()
        registry.forgetBridge(manual)
        gate.complete(Unit)
        running.await()
        assertThat(registry.networks.value).isEmpty()
    }

    @Test
    fun `a bridge removed during a refresh is not used by that refresh's membership pass, or by later ones`() = runTest {
        val manual = "https://bridges.example.org/telegram"
        directory.discoverResult = DiscoveryResult.CouldNotAsk
        directory.manualUrls = listOf(manual)
        directory.whoamiResults[manual] = BridgeResult.Success(aWhoami(networkId = "telegram", name = "Telegram"))
        gateway.memberships[A_SPACE_ID] = RoomMembership.INVITED
        val registry = createRegistry()
        val gate = CompletableDeferred<Unit>()
        directory.whoamiGate = gate
        val running = async { registry.refresh() }
        runCurrent()
        directory.manualUrls = emptyList()
        registry.forgetBridge(manual)
        gate.complete(Unit)
        val result = running.await()
        assertThat(result.reachableBridgeCount).isEqualTo(0)
        assertThat(result.bridgeCount).isEqualTo(0)
        registry.refreshMemberships()
        // The removed bridge's space was never joined.
        assertThat(gateway.joinCalls).isEmpty()
    }

    @Test
    fun `a chat the space lists before its invite has synced is waited for, then accepted`() = runTest {
        val registry = createRegistry()
        withJoinedSpaceListing(1)
        val first = registry.refresh()
        assertThat(gateway.joinCalls).isEmpty()
        assertThat(first.chatsWaitingForInvite).isEqualTo(1)
        assertThat(first.needsAnotherRefresh).isTrue()

        // The invite arrives; the space's rooms did not change, so only the caller's retry finds it.
        gateway.memberships[room(1)] = RoomMembership.INVITED
        val second = registry.refreshMemberships()
        assertThat(gateway.joinCalls).containsExactly(room(1))
        assertThat(second.chatsWaitingForInvite).isEqualTo(0)
        assertThat(second.needsAnotherRefresh).isFalse()
    }

    @Test
    fun `chats joined in earlier batches are remembered when the pass is stopped between batches`() = runTest {
        val memory = aMemory()
        val registry = DefaultBridgeRegistry(
            directory = directory,
            gateway = gateway,
            store = null,
            scope = backgroundScope,
            config = RegistryConfig(joinBatchSize = 1, pauseBetweenBatchesMs = 10_000, saveDelayMs = 100),
            leftRooms = memory,
        )
        withJoinedSpaceListing(1, 2)
        gateway.memberships[room(1)] = RoomMembership.INVITED
        gateway.memberships[room(2)] = RoomMembership.INVITED
        val pass = async { registry.refresh() }
        runCurrent()
        // The first batch is joined; the pass waits before the second.
        assertThat(gateway.joinCalls).containsExactly(room(1))
        registry.cancelRefresh()
        assertThat(pass.await().cancelled).isTrue()
        assertThat(gateway.joinCalls).containsExactly(room(1))
        assertThat(memory.wasJoined(room(1))).isTrue()
        assertThat(memory.wasJoined(room(2))).isFalse()
    }

    @Test
    fun `a membership pass asked during a full refresh gets its own pass afterwards`() = runTest {
        val registry = createRegistry()
        withJoinedSpaceListing(1)
        registry.refresh()
        val gate = CompletableDeferred<Unit>()
        directory.discoverGate = gate
        val full = async { registry.refresh() }
        runCurrent()
        // A new chat appears while the full refresh is still asking the homeserver.
        val pass = async { registry.refreshMemberships() }
        runCurrent()
        gate.complete(Unit)
        full.await()
        pass.await()
        // The full refresh ran discovery again; the membership pass after it did not, but it did run.
        assertThat(directory.discoverCalls).isEqualTo(2)
        assertThat(gateway.joinedRoomIdsCalls).isEqualTo(3)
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
