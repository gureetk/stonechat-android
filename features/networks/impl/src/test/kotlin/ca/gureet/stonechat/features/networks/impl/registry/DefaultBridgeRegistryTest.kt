/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.registry

import ca.gureet.stonechat.features.networks.api.BridgeReachability
import ca.gureet.stonechat.features.networks.api.DiscoveryOutcome
import ca.gureet.stonechat.features.networks.api.NetworkBadge
import ca.gureet.stonechat.features.networks.impl.client.BridgeError
import ca.gureet.stonechat.features.networks.impl.client.BridgeResult
import ca.gureet.stonechat.features.networks.impl.discovery.DiscoveryResult
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultBridgeRegistryTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val directory = FakeBridgeDirectory()
    private val gateway = FakeBridgeRoomGateway()
    private val badge = NetworkBadge(networkId = "whatsapp", name = "WhatsApp", iconMxcUrl = "mxc://example.org/whatsapp")

    private fun TestScope.createRegistry(
        store: BridgeRegistryStore? = null,
        config: RegistryConfig = RegistryConfig(pauseBetweenBatchesMs = 10, saveDelayMs = 100),
    ) = DefaultBridgeRegistry(
        directory = directory,
        gateway = gateway,
        store = store,
        scope = backgroundScope,
        config = config,
    )

    private fun TestScope.aStore(file: File = File(temporaryFolder.root, REGISTRY_FILE_NAME)) =
        BridgeRegistryStore(file, StandardTestDispatcher(testScheduler), allowCleartext = false)

    /** Background work (the save, the load) is not run by advanceUntilIdle, so advance the clock past it. */
    private fun TestScope.settle() {
        testScheduler.advanceTimeBy(10_000)
        testScheduler.runCurrent()
    }

    @Test
    fun `an invited space is joined`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        gateway.memberships[A_SPACE_ID] = RoomMembership.INVITED
        val registry = createRegistry()
        val result = registry.refresh()
        assertThat(gateway.joinCalls).containsExactly(A_SPACE_ID)
        assertThat(result.spacesJoined).isEqualTo(1)
        assertThat(result.needsAnotherRefresh).isTrue()
        assertThat(result.discovery).isEqualTo(DiscoveryOutcome.FOUND)
        assertThat(result.reachableBridgeCount).isEqualTo(1)
        assertThat(registry.networks.value.single().name).isEqualTo("WhatsApp")
    }

    @Test
    fun `an already joined space is not joined again`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        gateway.memberships[A_SPACE_ID] = RoomMembership.JOINED
        val registry = createRegistry()
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, emptyList())))
        runCurrent()
        val result = registry.refresh()
        assertThat(gateway.joinCalls).isEmpty()
        assertThat(result.spacesJoined).isEqualTo(0)
        assertThat(result.needsAnotherRefresh).isFalse()
    }

    @Test
    fun `a space the user left or was banned from is left alone`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(
            aWhoami(logins = listOf(aLogin(id = "a", spaceRoomId = A_SPACE_ID), aLogin(id = "b", spaceRoomId = ANOTHER_SPACE_ID)))
        )
        gateway.memberships[A_SPACE_ID] = RoomMembership.LEFT
        gateway.memberships[ANOTHER_SPACE_ID] = RoomMembership.BANNED
        val result = createRegistry().refresh()
        assertThat(gateway.joinCalls).isEmpty()
        assertThat(result.needsAnotherRefresh).isFalse()
    }

    @Test
    fun `missing room info means pending, then the space is joined once it is there`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        val registry = createRegistry()
        val first = registry.refresh()
        assertThat(first.spacesPending).isEqualTo(1)
        assertThat(first.needsAnotherRefresh).isTrue()
        assertThat(gateway.joinCalls).isEmpty()

        gateway.memberships[A_SPACE_ID] = RoomMembership.INVITED
        val second = registry.refresh()
        assertThat(second.spacesPending).isEqualTo(0)
        assertThat(second.spacesJoined).isEqualTo(1)
        assertThat(gateway.joinCalls).containsExactly(A_SPACE_ID)
    }

    @Test
    fun `a login without a space yet is skipped until the space appears`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami(logins = listOf(aLogin(spaceRoomId = null))))
        gateway.memberships[A_SPACE_ID] = RoomMembership.INVITED
        val registry = createRegistry()
        val first = registry.refresh()
        assertThat(gateway.joinCalls).isEmpty()
        // The bridge makes the space once the login connects: come back.
        assertThat(first.loginsWithoutSpace).isEqualTo(1)
        assertThat(first.needsAnotherRefresh).isTrue()

        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        val second = registry.refresh()
        assertThat(gateway.joinCalls).containsExactly(A_SPACE_ID)
        assertThat(second.loginsWithoutSpace).isEqualTo(0)
    }

    @Test
    fun `an invite inside the bridge space is accepted only when the network's bot sent it`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        gateway.memberships[A_SPACE_ID] = RoomMembership.JOINED
        (1..4).forEach { gateway.memberships[room(it)] = RoomMembership.INVITED }
        // A room that another space claims into the bridge space (m.space.parent), invited by its owner.
        gateway.inviters[room(2)] = UserId("@stranger:example.org")
        // Another bridge's bot.
        gateway.inviters[room(3)] = UserId("@signalbot:example.org")
        // Unknown inviter.
        gateway.inviters[room(4)] = null
        val registry = createRegistry()
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, (1..4).map { room(it) })))
        runCurrent()
        val result = registry.refresh()
        assertThat(gateway.joinCalls).containsExactly(room(1))
        assertThat(result.invitesAccepted).isEqualTo(1)
        // Invites from someone else are not counted as remaining, or the caller would refresh for ever.
        assertThat(result.invitesRemaining).isEqualTo(0)
        // An unknown inviter may only not have synced yet: the caller asks again, a bounded number of times.
        assertThat(result.chatsWaitingForInvite).isEqualTo(1)
        assertThat(result.needsAnotherRefresh).isTrue()

        // Once the invite's sender is known to be someone else, nothing is left to wait for.
        gateway.inviters[room(4)] = UserId("@stranger:example.org")
        val again = registry.refreshMemberships()
        assertThat(again.chatsWaitingForInvite).isEqualTo(0)
        assertThat(again.needsAnotherRefresh).isFalse()
        assertThat(gateway.joinCalls).containsExactly(room(1))
    }

    @Test
    fun `a bridge without a known bot gets no invites accepted`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami(bot = null))
        gateway.memberships[A_SPACE_ID] = RoomMembership.JOINED
        gateway.memberships[room(1)] = RoomMembership.INVITED
        val registry = createRegistry()
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(room(1)))))
        runCurrent()
        registry.refresh()
        assertThat(gateway.joinCalls).isEmpty()
    }

    @Test
    fun `invites are accepted only for rooms inside the user's bridge space`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        gateway.memberships[A_SPACE_ID] = RoomMembership.JOINED
        gateway.memberships[room(1)] = RoomMembership.INVITED
        gateway.memberships[room(2)] = RoomMembership.INVITED
        gateway.memberships[room(3)] = RoomMembership.JOINED
        gateway.memberships[room(4)] = RoomMembership.LEFT
        val outsider = RoomId("!outsider:example.org")
        val otherSpace = RoomId("!someone-elses-space:example.org")
        gateway.memberships[outsider] = RoomMembership.INVITED
        gateway.memberships[room(9)] = RoomMembership.INVITED
        val registry = createRegistry()
        gateway.filters.emit(
            listOf(
                SpaceRooms(A_SPACE_ID, listOf(room(1), room(2), room(3), room(4))),
                SpaceRooms(otherSpace, listOf(room(9))),
            )
        )
        runCurrent()
        val result = registry.refresh()
        assertThat(gateway.joinCalls).containsExactly(room(1), room(2))
        assertThat(result.invitesAccepted).isEqualTo(2)
        assertThat(result.invitesRemaining).isEqualTo(0)
        assertThat(gateway.memberships[outsider]).isEqualTo(RoomMembership.INVITED)
        assertThat(gateway.memberships[room(9)]).isEqualTo(RoomMembership.INVITED)
        assertThat(registry.networkFor(room(1))).isEqualTo(badge)
        assertThat(registry.networkFor(room(3))).isEqualTo(badge)
        assertThat(registry.networkFor(outsider)).isNull()
        assertThat(registry.networkFor(room(9))).isNull()
        assertThat(registry.roomsOf("whatsapp")).containsExactly(room(1), room(2), room(3), room(4))
        assertThat(registry.roomsOf("signal")).isEmpty()
    }

    @Test
    fun `chats are not touched when the joined rooms cannot be read`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        gateway.memberships[A_SPACE_ID] = RoomMembership.JOINED
        gateway.memberships[room(1)] = RoomMembership.INVITED
        gateway.joinedRoomIdsAvailable = false
        val registry = createRegistry()
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(room(1)))))
        runCurrent()
        val result = registry.refresh()
        assertThat(gateway.joinCalls).isEmpty()
        // The caller is told to try again, rather than "nothing left to do".
        assertThat(result.joinedRoomsUnavailable).isTrue()
        assertThat(result.needsAnotherRefresh).isTrue()
    }

    @Test
    fun `a rate limited join waits for the time given and carries on`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        gateway.memberships[A_SPACE_ID] = RoomMembership.JOINED
        gateway.memberships[room(1)] = RoomMembership.INVITED
        gateway.memberships[room(2)] = RoomMembership.INVITED
        var limited = false
        gateway.joinBehaviour = { roomId ->
            if (roomId == room(1) && !limited) {
                limited = true
                JoinOutcome.RateLimited(retryAfterMs = 30_000)
            } else {
                JoinOutcome.Joined
            }
        }
        val registry = createRegistry()
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(room(1), room(2)))))
        runCurrent()
        val start = currentTime
        val result = registry.refresh()
        assertThat(currentTime - start).isAtLeast(30_000)
        assertThat(result.invitesAccepted).isEqualTo(2)
        assertThat(gateway.joinCalls.count { it == room(1) }).isEqualTo(2)
    }

    @Test
    fun `a join that keeps being rate limited gives up and is left for later`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        gateway.memberships[A_SPACE_ID] = RoomMembership.JOINED
        gateway.memberships[room(1)] = RoomMembership.INVITED
        gateway.joinBehaviour = { JoinOutcome.RateLimited(retryAfterMs = null) }
        val registry = createRegistry(config = RegistryConfig(maxAttemptsPerJoin = 3, defaultRateLimitWaitMs = 1_000))
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(room(1)))))
        runCurrent()
        val start = currentTime
        val result = registry.refresh()
        assertThat(gateway.joinCalls).hasSize(3)
        // Waits between attempts only, not after the last one.
        assertThat(currentTime - start).isEqualTo(2_000)
        assertThat(result.invitesRemaining).isEqualTo(1)
        assertThat(result.needsAnotherRefresh).isTrue()
    }

    @Test
    fun `a backlog is worked down over several refreshes, in batches`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        gateway.memberships[A_SPACE_ID] = RoomMembership.JOINED
        val rooms = (1..250).map { room(it) }
        rooms.forEach { gateway.memberships[it] = RoomMembership.INVITED }
        val registry = createRegistry(config = RegistryConfig(maxJoinsPerRefresh = 100, joinBatchSize = 5, pauseBetweenBatchesMs = 1_000))
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, rooms)))
        runCurrent()
        val start = currentTime
        val first = registry.refresh()
        assertThat(first.invitesAccepted).isEqualTo(100)
        assertThat(first.invitesRemaining).isEqualTo(150)
        // 20 batches of 5, with a pause between batches.
        assertThat(currentTime - start).isEqualTo(19_000)
        assertThat(registry.refresh().invitesRemaining).isEqualTo(50)
        val last = registry.refresh()
        assertThat(last.invitesRemaining).isEqualTo(0)
        assertThat(last.needsAnotherRefresh).isFalse()
        assertThat(gateway.joinCalls).hasSize(250)
        assertThat(gateway.joinCalls.toSet()).hasSize(250)
    }

    @Test
    fun `a refresh can be cancelled`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        gateway.memberships[A_SPACE_ID] = RoomMembership.JOINED
        val rooms = (1..50).map { room(it) }
        rooms.forEach { gateway.memberships[it] = RoomMembership.INVITED }
        val registry = createRegistry(config = RegistryConfig(joinBatchSize = 5, pauseBetweenBatchesMs = 1_000))
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, rooms)))
        runCurrent()
        val running = async { registry.refresh() }
        testScheduler.advanceTimeBy(2_500)
        registry.cancelRefresh()
        val result = running.await()
        assertThat(result.cancelled).isTrue()
        assertThat(gateway.joinCalls.size).isLessThan(50)
        assertThat(registry.networks.value).isNotEmpty()
    }

    @Test
    fun `only one refresh runs at a time, and callers that come during one share the next`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        gateway.memberships[A_SPACE_ID] = RoomMembership.INVITED
        val gate = CompletableDeferred<Unit>()
        directory.discoverGate = gate
        val registry = createRegistry()
        val first = async { registry.refresh() }
        runCurrent()
        // These come while the first is running: it may have read the bridges before their change.
        val second = async { registry.refresh() }
        val third = async { registry.refresh() }
        runCurrent()
        assertThat(directory.discoverCalls).isEqualTo(1)
        gate.complete(Unit)
        first.await()
        assertThat(second.await()).isEqualTo(third.await())
        // One more pass for both, never two at once.
        assertThat(directory.discoverCalls).isEqualTo(2)
        assertThat(gateway.joinCalls).containsExactly(A_SPACE_ID)
    }

    @Test
    fun `an unreachable bridge keeps its last data and does not hide the others`() = runTest {
        directory.discoverResult = DiscoveryResult.Found(listOf(A_BRIDGE_URL, ANOTHER_BRIDGE_URL))
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami(managementRoom = A_MANAGEMENT_ROOM_ID.value))
        directory.whoamiResults[ANOTHER_BRIDGE_URL] = BridgeResult.Success(
            aWhoami(networkId = "signal", name = "Signal", bot = "@signalbot:example.org", logins = emptyList())
        )
        val registry = createRegistry()
        registry.refresh()
        assertThat(registry.networks.value.map { it.reachability }).containsExactly(BridgeReachability.REACHABLE, BridgeReachability.REACHABLE)

        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Failure(BridgeError.Unreachable)
        val result = registry.refresh()
        assertThat(result.reachableBridgeCount).isEqualTo(1)
        val (first, second) = registry.networks.value
        assertThat(first.reachability).isEqualTo(BridgeReachability.UNREACHABLE)
        assertThat(first.name).isEqualTo("WhatsApp")
        assertThat(first.logins).hasSize(1)
        assertThat(second.reachability).isEqualTo(BridgeReachability.REACHABLE)
        assertThat(registry.hiddenRoomIds.value).containsExactly(A_MANAGEMENT_ROOM_ID)
        assertThat(registry.botUserIds.value).containsExactly(UserId("@whatsappbot:example.org"), UserId("@signalbot:example.org"))
    }

    @Test
    fun `a bridge that refuses the token is marked unauthorised, not unreachable`() = runTest {
        directory.discoverResult = DiscoveryResult.Found(listOf(A_BRIDGE_URL, ANOTHER_BRIDGE_URL))
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Failure(BridgeError.Unauthorised)
        directory.whoamiResults[ANOTHER_BRIDGE_URL] = BridgeResult.Failure(BridgeError.NotAllowed("no"))
        val registry = createRegistry()
        registry.refresh()
        val (first, second) = registry.networks.value
        assertThat(first.reachability).isEqualTo(BridgeReachability.UNAUTHORISED)
        assertThat(first.networkId).isEqualTo("bridges.example.org")
        assertThat(second.reachability).isEqualTo(BridgeReachability.NOT_ALLOWED)
    }

    @Test
    fun `a bridge that does not answer in time is unreachable`() = runTest {
        val slow = object : BridgeDirectory by directory {
            override suspend fun whoami(bridgeUrl: String): BridgeResult<ca.gureet.stonechat.features.networks.impl.client.Whoami> {
                kotlinx.coroutines.delay(60_000)
                return BridgeResult.Success(aWhoami())
            }
        }
        val registry = DefaultBridgeRegistry(slow, gateway, null, backgroundScope, RegistryConfig(bridgeTimeoutMs = 1_000))
        val result = registry.refresh()
        assertThat(result.reachableBridgeCount).isEqualTo(0)
        assertThat(registry.networks.value.single().reachability).isEqualTo(BridgeReachability.UNREACHABLE)
    }

    @Test
    fun `no bridges published clears the networks, could not ask keeps them`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        val registry = createRegistry()
        registry.refresh()
        assertThat(registry.networks.value).hasSize(1)

        directory.discoverResult = DiscoveryResult.CouldNotAsk
        assertThat(registry.refresh().discovery).isEqualTo(DiscoveryOutcome.COULD_NOT_ASK)
        assertThat(registry.networks.value).hasSize(1)

        directory.discoverResult = DiscoveryResult.NonePublished
        assertThat(registry.refresh().discovery).isEqualTo(DiscoveryOutcome.NONE_PUBLISHED)
        assertThat(registry.networks.value).isEmpty()
        assertThat(registry.botUserIds.value).isEmpty()
    }

    @Test
    fun `filters update badges, and empty or partial emissions erase nothing`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(
            aWhoami(logins = listOf(aLogin(id = "a", spaceRoomId = A_SPACE_ID), aLogin(id = "b", spaceRoomId = ANOTHER_SPACE_ID)))
        )
        gateway.memberships[A_SPACE_ID] = RoomMembership.JOINED
        gateway.memberships[ANOTHER_SPACE_ID] = RoomMembership.JOINED
        val registry = createRegistry()
        registry.refresh()
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(room(1))), SpaceRooms(ANOTHER_SPACE_ID, listOf(room(2)))))
        runCurrent()
        assertThat(registry.roomBadges.value.keys).containsExactly(room(1), room(2))

        gateway.filters.emit(emptyList())
        runCurrent()
        assertThat(registry.roomBadges.value.keys).containsExactly(room(1), room(2))

        // Only the first space: its rooms are replaced, the second space keeps its rooms.
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(room(3)))))
        runCurrent()
        assertThat(registry.roomBadges.value.keys).containsExactly(room(3), room(2))
    }

    @Test
    fun `a space listed at two levels gets the rooms of both`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        gateway.memberships[A_SPACE_ID] = RoomMembership.JOINED
        val registry = createRegistry()
        registry.refresh()
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(room(1))), SpaceRooms(A_SPACE_ID, listOf(room(1), room(2)))))
        runCurrent()
        assertThat(registry.roomsOf("whatsapp")).containsExactly(room(1), room(2))
    }

    @Test
    fun `saved state gives badges on a cold start, and an empty first emission does not erase it`() = runTest {
        val store = aStore()
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami(managementRoom = A_MANAGEMENT_ROOM_ID.value))
        gateway.memberships[A_SPACE_ID] = RoomMembership.JOINED
        val first = createRegistry(store)
        first.refresh()
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(room(1), room(2))), SpaceRooms(ANOTHER_SPACE_ID, listOf(room(9)))))
        settle()

        // A new app start: the SDK first emits nothing.
        val coldGateway = FakeBridgeRoomGateway()
        val cold = DefaultBridgeRegistry(directory, coldGateway, store, backgroundScope, RegistryConfig(saveDelayMs = 100))
        coldGateway.filters.emit(emptyList())
        settle()
        assertThat(cold.networkFor(room(1))).isEqualTo(badge)
        assertThat(cold.networkFor(room(2))).isEqualTo(badge)
        // Spaces that are not bridge spaces are not saved.
        assertThat(cold.networkFor(room(9))).isNull()
        assertThat(cold.networks.value.single().reachability).isEqualTo(BridgeReachability.NOT_CHECKED)
        assertThat(cold.hiddenRoomIds.value).containsExactly(A_MANAGEMENT_ROOM_ID)
        assertThat(cold.botUserIds.value).containsExactly(UserId("@whatsappbot:example.org"))
        assertThat(directory.discoverCalls).isEqualTo(1)
    }

    @Test
    fun `invites are not accepted from saved space data until the SDK lists the space again`() = runTest {
        val store = aStore()
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        gateway.memberships[A_SPACE_ID] = RoomMembership.JOINED
        createRegistry(store).refresh()
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(room(1)))))
        settle()

        // A new app start. room(1) has since left the space and the user was invited to it some other way.
        val coldGateway = FakeBridgeRoomGateway()
        coldGateway.memberships[A_SPACE_ID] = RoomMembership.JOINED
        coldGateway.memberships[room(1)] = RoomMembership.INVITED
        val cold = DefaultBridgeRegistry(directory, coldGateway, store, backgroundScope, RegistryConfig(saveDelayMs = 100))
        settle()
        assertThat(cold.networkFor(room(1))).isEqualTo(badge)
        val waiting = cold.refresh()
        assertThat(coldGateway.joinCalls).isEmpty()
        // The caller is told to come back once the SDK has listed the space.
        assertThat(waiting.spacesWaitingForRooms).isEqualTo(1)
        assertThat(waiting.needsAnotherRefresh).isTrue()

        // Once the SDK lists the space with the room in it, the invite is accepted.
        coldGateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(room(1)))))
        settle()
        val done = cold.refresh()
        assertThat(coldGateway.joinCalls).containsExactly(room(1))
        assertThat(done.spacesWaitingForRooms).isEqualTo(0)
    }

    @Test
    fun `invites in the space of a bridge that did not answer properly are not accepted`() = runTest {
        val failures = listOf(BridgeError.Unauthorised, BridgeError.Unreachable, BridgeError.MalformedAnswer, BridgeError.NotAllowed("no"))
        for (failure in failures) {
            val directory = FakeBridgeDirectory()
            val gateway = FakeBridgeRoomGateway()
            directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
            gateway.memberships[A_SPACE_ID] = RoomMembership.JOINED
            val registry = DefaultBridgeRegistry(directory, gateway, null, backgroundScope, RegistryConfig(saveDelayMs = 100))
            gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(room(1)))))
            runCurrent()
            registry.refresh()

            directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Failure(failure)
            gateway.memberships[room(1)] = RoomMembership.INVITED
            gateway.memberships[ANOTHER_SPACE_ID] = RoomMembership.INVITED
            val result = registry.refresh()
            assertThat(gateway.joinCalls).isEmpty()
            assertThat(result.reachableBridgeCount).isEqualTo(0)
        }
    }

    @Test
    fun `a bridge answering without its required parts keeps the saved network`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami(managementRoom = A_MANAGEMENT_ROOM_ID.value))
        gateway.memberships[A_SPACE_ID] = RoomMembership.JOINED
        val registry = createRegistry()
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(room(1)))))
        runCurrent()
        registry.refresh()
        // The client turns a `{}` whoami into MalformedAnswer.
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Failure(BridgeError.MalformedAnswer)
        registry.refresh()
        val network = registry.networks.value.single()
        assertThat(network.name).isEqualTo("WhatsApp")
        assertThat(network.logins.map { it.id }).containsExactly("login-1")
        assertThat(network.reachability).isEqualTo(BridgeReachability.ERROR)
        assertThat(registry.networkFor(room(1))).isEqualTo(badge)
        assertThat(registry.hiddenRoomIds.value).containsExactly(A_MANAGEMENT_ROOM_ID)
    }

    @Test
    fun `the registry's work runs in the work context it is given`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        gateway.memberships[A_SPACE_ID] = RoomMembership.INVITED
        var seen: String? = null
        gateway.joinBehaviour = {
            seen = "joined"
            JoinOutcome.Joined
        }
        val names = mutableListOf<String?>()
        val directory = object : BridgeDirectory by directory {
            override suspend fun discover(): DiscoveryResult {
                names += currentCoroutineContext()[CoroutineName]?.name
                return this@DefaultBridgeRegistryTest.directory.discover()
            }
        }
        val registry = DefaultBridgeRegistry(directory, gateway, null, backgroundScope, RegistryConfig(), workContext = CoroutineName("bridge-work"))
        registry.refresh()
        assertThat(names).containsExactly("bridge-work")
        assertThat(seen).isEqualTo("joined")
    }

    @Test
    fun `a refresh after a cancel waits for the cancelled one to finish`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        gateway.memberships[A_SPACE_ID] = RoomMembership.INVITED
        var running = 0
        var maxRunning = 0
        val release = CompletableDeferred<Unit>()
        gateway.joinBehaviour = { JoinOutcome.Joined }
        val slowGateway = object : BridgeRoomGateway by gateway {
            override suspend fun join(roomId: RoomId): JoinOutcome {
                running++
                maxRunning = maxOf(maxRunning, running)
                // Like a join already handed to the SDK: it finishes even when the refresh is cancelled.
                withContext(NonCancellable) { release.await() }
                running--
                return gateway.join(roomId)
            }
        }
        val registry = DefaultBridgeRegistry(directory, slowGateway, null, backgroundScope, RegistryConfig())
        val first = async { registry.refresh() }
        runCurrent()
        registry.cancelRefresh()
        val second = async { registry.refresh() }
        runCurrent()
        assertThat(maxRunning).isEqualTo(1)
        release.complete(Unit)
        assertThat(first.await().cancelled).isTrue()
        second.await()
        assertThat(maxRunning).isEqualTo(1)
    }

    @Test
    fun `saves that queue up out of order still leave the newest state`() = runTest {
        val file = File(temporaryFolder.root, REGISTRY_FILE_NAME)
        val store = aStore(file)
        var state = 1
        val old = async { store.save { snapshotWith(state) } }
        state = 2
        val new = async { store.save { snapshotWith(state) } }
        old.await()
        new.await()
        assertThat(store.load()!!.hiddenRoomIds).containsExactly(room(2))
    }

    private fun snapshotWith(n: Int) = RegistrySnapshot(emptyList(), setOf(room(n)), emptySet(), emptyMap())

    @Test
    fun `changes in a burst are saved once`() = runTest {
        val file = File(temporaryFolder.root, REGISTRY_FILE_NAME)
        val store = aStore(file)
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        gateway.memberships[A_SPACE_ID] = RoomMembership.JOINED
        val registry = createRegistry(store, RegistryConfig(saveDelayMs = 1_000))
        registry.refresh()
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(room(1)))))
        runCurrent()
        assertThat(file.exists()).isFalse()
        settle()
        assertThat(file.exists()).isTrue()
        assertThat(file.readText()).doesNotContain("token")
    }
}
