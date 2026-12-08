/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.registry

import ca.gureet.stonechat.features.networks.impl.client.BridgeResult
import ca.gureet.stonechat.features.networks.impl.discovery.DiscoveryResult
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * M7 Part 1: the registry follows the spaces the network's bot created below a login's space, for chat invites. The chats
 * in them get no badge from the walk (second M7 audit, B1): their badge comes from bridge info (`DefaultRoomOriginsTest`).
 * The fake gateway cannot model the attack itself (creators forged in an invite from another server), because the fake is
 * what the registry trusts: these tests show that whatever the creators say, a nested chat gets no badge here.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DefaultBridgeRegistryNestedTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val directory = FakeBridgeDirectory()
    private val gateway = FakeBridgeRoomGateway()
    private val outsider = UserId("@outsider:example.org")
    private val community = RoomId("!community:example.org")
    private val category = RoomId("!category:example.org")
    private val bot = setOf(A_BOT_USER_ID)

    private fun TestScope.createRegistry(
        store: BridgeRegistryStore? = null,
        leftRooms: LeftRoomMemory? = null,
    ) = DefaultBridgeRegistry(
        directory = directory,
        gateway = gateway,
        store = store,
        scope = backgroundScope,
        config = RegistryConfig(pauseBetweenBatchesMs = 10, saveDelayMs = 100),
        leftRooms = leftRooms,
    )

    private fun TestScope.aStore() =
        BridgeRegistryStore(File(temporaryFolder.root, REGISTRY_FILE_NAME), StandardTestDispatcher(testScheduler), allowCleartext = false)

    private fun TestScope.settle() {
        testScheduler.advanceTimeBy(10_000)
        testScheduler.runCurrent()
    }

    /** A space the bot made, with the bot's chats under it. */
    private fun botSpace(space: RoomId, rooms: List<RoomId> = emptyList()) {
        gateway.spaces += space
        gateway.creatorsOf[space] = bot
        rooms.forEach { if (it !in gateway.spaces) gateway.notSpaces += it }
        rooms.forEach { gateway.creatorsOf.putIfAbsent(it, bot) }
    }

    private fun joined(rooms: List<RoomId>) = rooms.forEach { gateway.memberships[it] = RoomMembership.JOINED }

    @Test
    fun `a community the bot made is followed, and its chats get no badge from the walk`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        joined(listOf(A_SPACE_ID, community, room(1), room(2), room(3)))
        gateway.notSpaces += room(1)
        // The creators say the bot made every room: still no badge for the community's chats.
        botSpace(community, listOf(room(2), room(3)))
        val registry = createRegistry()
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(room(1), community)), SpaceRooms(community, listOf(room(2), room(3)))))
        runCurrent()
        registry.refresh()
        assertThat(registry.nestedSpaceIds).containsExactly(community)
        assertThat(registry.networkFor(room(2))).isNull()
        assertThat(registry.networkFor(room(3))).isNull()
        // The login space's own chat keeps M3's badge.
        assertThat(registry.roomsOf("whatsapp")).containsExactly(room(1))
    }

    @Test
    fun `a nested space the bot did not make is not followed`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        val spoof = RoomId("!spoof:example.org")
        joined(listOf(A_SPACE_ID, spoof, room(5)))
        gateway.spaces += spoof
        gateway.creatorsOf[spoof] = setOf(outsider)
        gateway.creatorsOf[room(5)] = bot
        val registry = createRegistry()
        // The SDK lists a space that claims (m.space.parent) to sit under the bridge space.
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(spoof)), SpaceRooms(spoof, listOf(room(5)))))
        runCurrent()
        registry.refresh()
        assertThat(registry.nestedSpaceIds).isEmpty()
        assertThat(registry.networkFor(room(5))).isNull()
        assertThat(registry.roomsOf("whatsapp")).doesNotContain(room(5))
        // The spoofing space itself gets no badge either.
        assertThat(registry.networkFor(spoof)).isNull()
    }

    @Test
    fun `a chat someone else made that claims the bridge space as its parent gets no badge`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        val claimed = room(7)
        joined(listOf(A_SPACE_ID, claimed, room(1), room(8)))
        gateway.notSpaces += listOf(claimed, room(1), room(8))
        gateway.creatorsOf[claimed] = setOf(outsider)
        gateway.creatorsOf[room(1)] = bot
        // room(8): creators not known yet. It keeps M3's badge.
        val registry = createRegistry()
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(room(1), claimed, room(8)))))
        runCurrent()
        registry.refresh()
        assertThat(registry.networkFor(claimed)).isNull()
        assertThat(registry.roomsOf("whatsapp")).containsExactly(room(1), room(8))
    }

    @Test
    fun `no room inside the bot's community gets a badge from the walk, whoever made it`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        joined(listOf(A_SPACE_ID, community, room(2), room(6)))
        botSpace(community, listOf(room(2)))
        gateway.notSpaces += room(6)
        gateway.creatorsOf[room(6)] = setOf(outsider)
        val registry = createRegistry()
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(community)), SpaceRooms(community, listOf(room(2), room(6)))))
        runCurrent()
        registry.refresh()
        assertThat(registry.networkFor(room(2))).isNull()
        assertThat(registry.networkFor(room(6))).isNull()
    }

    @Test
    fun `a community whose creators are not known yet is followed once they are`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        joined(listOf(A_SPACE_ID, community, room(2)))
        gateway.spaces += community
        gateway.notSpaces += room(2)
        val registry = createRegistry()
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(community)), SpaceRooms(community, listOf(room(2)))))
        runCurrent()
        registry.refresh()
        assertThat(registry.nestedSpaceIds).isEmpty()
        gateway.creatorsOf[community] = bot
        registry.refreshMemberships()
        assertThat(registry.nestedSpaceIds).containsExactly(community)
        assertThat(registry.networkFor(room(2))).isNull()
    }

    @Test
    fun `a cycle of spaces ends`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        joined(listOf(A_SPACE_ID, community, category, room(2)))
        botSpace(community, listOf(category))
        botSpace(category, listOf(community, room(2)))
        val registry = createRegistry()
        gateway.filters.emit(
            listOf(
                SpaceRooms(A_SPACE_ID, listOf(community)),
                SpaceRooms(community, listOf(category)),
                SpaceRooms(category, listOf(community, room(2))),
            )
        )
        runCurrent()
        registry.refresh()
        assertThat(registry.nestedSpaceIds).containsExactly(community, category)
        assertThat(registry.roomsOf("whatsapp")).isEmpty()
    }

    @Test
    fun `spaces below the login space are followed down to the depth limit`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        // Like a Discord server: the guild, a category under it, a channel under the category. Then deeper spaces.
        val s = (1..6).map { RoomId("!s$it:example.org") }
        joined(listOf(A_SPACE_ID, *s.toTypedArray(), room(2), room(4), room(5)))
        botSpace(s[0], listOf(s[1]))
        botSpace(s[1], listOf(s[2], room(2)))
        botSpace(s[2], listOf(s[3]))
        botSpace(s[3], listOf(s[4], room(4)))
        botSpace(s[4], listOf(room(5)))
        val registry = createRegistry()
        gateway.filters.emit(
            listOf(
                SpaceRooms(A_SPACE_ID, listOf(s[0])),
                SpaceRooms(s[0], listOf(s[1])),
                SpaceRooms(s[1], listOf(s[2], room(2))),
                SpaceRooms(s[2], listOf(s[3])),
                SpaceRooms(s[3], listOf(s[4], room(4))),
                SpaceRooms(s[4], listOf(room(5))),
            )
        )
        runCurrent()
        registry.refresh()
        // s[3] is the fourth and last space followed; s[4], a fifth level, is not. No chat gets a badge from the walk.
        assertThat(registry.nestedSpaceIds).containsExactly(s[0], s[1], s[2], s[3])
        listOf(room(2), room(4), room(5), s[4]).forEach { assertThat(registry.networkFor(it)).isNull() }
    }

    @Test
    fun `room version 12 additional creators naming the bot do not make a room the bot's`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        val evilSpace = RoomId("!evil-space:example.org")
        val coCreated = setOf(outsider, A_BOT_USER_ID)
        // The outsider created these and named the bot in additional_creators: the SDK lists both as creators.
        joined(listOf(A_SPACE_ID, evilSpace, community, room(1), room(2), room(3)))
        gateway.spaces += evilSpace
        gateway.creatorsOf[evilSpace] = coCreated
        gateway.creatorsOf[room(1)] = bot
        botSpace(community, listOf(room(2)))
        gateway.notSpaces += listOf(room(1), room(3), room(4))
        gateway.creatorsOf[room(3)] = coCreated
        gateway.creatorsOf[room(4)] = bot
        gateway.memberships[room(4)] = RoomMembership.INVITED
        val claimedChat = room(5)
        gateway.notSpaces += claimedChat
        gateway.creatorsOf[claimedChat] = coCreated
        joined(listOf(claimedChat))
        val registry = createRegistry()
        gateway.filters.emit(
            listOf(
                SpaceRooms(A_SPACE_ID, listOf(evilSpace, community, claimedChat)),
                SpaceRooms(evilSpace, listOf(room(1), room(4))),
                SpaceRooms(community, listOf(room(2), room(3))),
            )
        )
        runCurrent()
        registry.refresh()
        // The co-created space is not followed: its chat gets no badge, and the bot's invite in it is not accepted.
        assertThat(registry.networkFor(evilSpace)).isNull()
        assertThat(registry.networkFor(room(1))).isNull()
        assertThat(gateway.joinCalls).doesNotContain(room(4))
        assertThat(registry.nestedSpaceIds).containsExactly(community)
        // No chat in the bot's real community gets a badge from the walk, and a co-created one claiming the bridge space neither.
        assertThat(registry.networkFor(room(2))).isNull()
        assertThat(registry.networkFor(room(3))).isNull()
        assertThat(registry.networkFor(claimedChat)).isNull()
        assertThat(madeOnlyBy(coCreated, A_BOT_USER_ID)).isFalse()
        assertThat(madeOnlyBy(bot, A_BOT_USER_ID)).isTrue()
        assertThat(madeOnlyBy(null, A_BOT_USER_ID)).isNull()
    }

    @Test
    fun `a room one network rejects keeps the badge of the network whose bot made it`() = runTest {
        val signalBot = UserId("@signalbot:example.org")
        directory.discoverResult = DiscoveryResult.Found(listOf(A_BRIDGE_URL, ANOTHER_BRIDGE_URL))
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        directory.whoamiResults[ANOTHER_BRIDGE_URL] = BridgeResult.Success(
            aWhoami(networkId = "signal", name = "Signal", bot = signalBot.value, logins = listOf(aLogin(id = "login-2", spaceRoomId = ANOTHER_SPACE_ID)))
        )
        val shared = room(9)
        joined(listOf(A_SPACE_ID, ANOTHER_SPACE_ID, shared))
        gateway.notSpaces += shared
        gateway.creatorsOf[shared] = setOf(signalBot)
        val registry = createRegistry()
        // Both bridge spaces list it (one through a parent claim); only Signal's bot made it.
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(shared)), SpaceRooms(ANOTHER_SPACE_ID, listOf(shared))))
        runCurrent()
        registry.refresh()
        assertThat(registry.networkFor(shared)?.networkId).isEqualTo("signal")
        assertThat(registry.roomsOf("whatsapp")).doesNotContain(shared)
    }

    @Test
    fun `a login space listed in a space list gets no badge`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(
            aWhoami(logins = listOf(aLogin(), aLogin(id = "login-2", spaceRoomId = ANOTHER_SPACE_ID)))
        )
        joined(listOf(A_SPACE_ID, ANOTHER_SPACE_ID, room(1)))
        gateway.notSpaces += room(1)
        gateway.creatorsOf[room(1)] = bot
        val registry = createRegistry()
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(A_SPACE_ID, ANOTHER_SPACE_ID, room(1)))))
        runCurrent()
        registry.refresh()
        assertThat(registry.networkFor(room(1))?.networkId).isEqualTo("whatsapp")
        assertThat(registry.networkFor(A_SPACE_ID)).isNull()
        assertThat(registry.networkFor(ANOTHER_SPACE_ID)).isNull()
    }

    @Test
    fun `a joined community the SDK has not listed yet asks for another refresh`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        joined(listOf(A_SPACE_ID, community))
        botSpace(community)
        val registry = createRegistry()
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(community))))
        runCurrent()
        val first = registry.refresh()
        assertThat(first.spacesWaitingForRooms).isEqualTo(1)
        assertThat(first.needsAnotherRefresh).isTrue()

        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(community)), SpaceRooms(community, emptyList())))
        runCurrent()
        assertThat(registry.refreshMemberships().spacesWaitingForRooms).isEqualTo(0)
    }

    @Test
    fun `a nested space the SDK never lists on its own does not keep asking for refreshes`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        // Like the SDK: a list for the login space (its direct rooms) and one for the guild (every room below it). The
        // category, a space two levels down, gets no list of its own.
        joined(listOf(A_SPACE_ID, community, category, room(2)))
        botSpace(community, listOf(category))
        botSpace(category, listOf(room(2)))
        val registry = createRegistry()
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(community)), SpaceRooms(community, listOf(category, room(2)))))
        runCurrent()
        val result = registry.refresh()
        assertThat(result.spacesWaitingForRooms).isEqualTo(0)
        assertThat(result.needsAnotherRefresh).isFalse()
        assertThat(registry.nestedSpaceIds).containsExactly(community, category)
    }

    @Test
    fun `the walk stops after a set number of rooms`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        val many = (1..MAX_NESTED_WALK_ROOMS + 50).map { RoomId("!many$it:example.org") }
        joined(listOf(A_SPACE_ID, community))
        botSpace(community)
        many.forEach { botSpace(it) }
        val registry = createRegistry()
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(community)), SpaceRooms(community, many)))
        runCurrent()
        registry.refresh()
        val followed = registry.nestedSpaceIds
        assertThat(followed.size).isAtMost(MAX_NESTED_WALK_ROOMS)
        assertThat(followed.size).isAtLeast(MAX_NESTED_WALK_ROOMS - 10)
    }

    @Test
    fun `the membership pass looks at a bounded number of candidates`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        val many = (1..MAX_MEMBERSHIP_CANDIDATES + 50).map { RoomId("!invited$it:example.org") }
        joined(listOf(A_SPACE_ID))
        many.forEach { gateway.memberships[it] = RoomMembership.INVITED }
        val registry = createRegistry()
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, many)))
        runCurrent()
        val result = registry.refresh()
        assertThat(result.invitesAccepted + result.invitesRemaining).isAtMost(MAX_MEMBERSHIP_CANDIDATES)
        assertThat(result.invitesAccepted + result.invitesRemaining).isAtLeast(MAX_MEMBERSHIP_CANDIDATES - 10)
    }

    @Test
    fun `a joined room is read once across walks, an invited one each time`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        joined(listOf(A_SPACE_ID, community, room(2)))
        botSpace(community, listOf(room(2)))
        gateway.memberships[room(3)] = RoomMembership.INVITED
        gateway.notSpaces += room(3)
        gateway.creatorsOf[room(3)] = bot
        val registry = createRegistry()
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(community, room(3))), SpaceRooms(community, listOf(room(2)))))
        runCurrent()
        registry.refresh()
        registry.refreshMemberships()
        registry.refreshMemberships()
        assertThat(gateway.roomFactsReads[community]).isEqualTo(1)
        assertThat(gateway.roomFactsReads[room(3)]).isGreaterThan(1)
    }

    @Test
    fun `an invited community is joined as a space, then its chats are accepted from the bot only`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        joined(listOf(A_SPACE_ID))
        gateway.memberships[community] = RoomMembership.INVITED
        gateway.memberships[room(2)] = RoomMembership.INVITED
        gateway.memberships[room(3)] = RoomMembership.INVITED
        gateway.inviters[room(3)] = outsider
        botSpace(community)
        val registry = createRegistry()
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(community))))
        runCurrent()
        val first = registry.refresh()
        assertThat(gateway.joinCalls).containsExactly(community)
        assertThat(first.spacesJoined).isEqualTo(1)
        assertThat(first.invitesAccepted).isEqualTo(0)
        assertThat(first.needsAnotherRefresh).isTrue()

        // The SDK now lists the joined community's own filter.
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(community)), SpaceRooms(community, listOf(room(2), room(3)))))
        runCurrent()
        val second = registry.refreshMemberships()
        assertThat(gateway.joinCalls).containsExactly(community, room(2))
        assertThat(second.invitesAccepted).isEqualTo(1)
        assertThat(gateway.memberships[room(3)]).isEqualTo(RoomMembership.INVITED)
    }

    @Test
    fun `chats of a community the bot did not make are never accepted`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        val spoof = RoomId("!spoof:example.org")
        joined(listOf(A_SPACE_ID, spoof))
        gateway.spaces += spoof
        gateway.creatorsOf[spoof] = setOf(outsider)
        gateway.memberships[room(2)] = RoomMembership.INVITED
        val registry = createRegistry()
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(spoof)), SpaceRooms(spoof, listOf(room(2)))))
        runCurrent()
        registry.refresh()
        // Even an invite the bot sent is left alone: the space it sits in is not the bridge's.
        assertThat(gateway.joinCalls).doesNotContain(room(2))
    }

    @Test
    fun `a nested space the user left is never joined again`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        joined(listOf(A_SPACE_ID))
        gateway.memberships[community] = RoomMembership.INVITED
        botSpace(community)
        val leftRooms = LeftRoomMemory(file = null)
        leftRooms.rememberLeft(listOf(community))
        val registry = createRegistry(leftRooms = leftRooms)
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(community))))
        runCurrent()
        registry.refresh()
        assertThat(gateway.joinCalls).isEmpty()
    }

    @Test
    fun `a chat of a joined community the user left is never accepted again`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        joined(listOf(A_SPACE_ID, community))
        botSpace(community)
        gateway.memberships[room(2)] = RoomMembership.INVITED
        val leftRooms = LeftRoomMemory(file = null)
        leftRooms.rememberLeft(listOf(room(2)))
        val registry = createRegistry(leftRooms = leftRooms)
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(community)), SpaceRooms(community, listOf(room(2)))))
        runCurrent()
        registry.refresh()
        assertThat(gateway.joinCalls).isEmpty()
    }

    @Test
    fun `chats of a big community the user is not in are counted as waiting`() = runTest {
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        joined(listOf(A_SPACE_ID, community))
        botSpace(community)
        val unknown = (100 until 400).map { room(it) }
        val registry = createRegistry()
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(community)), SpaceRooms(community, unknown)))
        runCurrent()
        val result = registry.refresh()
        // No room info: nothing joined, every chat waiting. NetworksStartup caps how often it retries for this.
        assertThat(gateway.joinCalls).isEmpty()
        assertThat(result.chatsWaitingForInvite).isEqualTo(300)
        assertThat(result.needsAnotherRefresh).isTrue()
    }

    @Test
    fun `nested spaces are saved and followed on a cold start, their chats still without a badge`() = runTest {
        val store = aStore()
        directory.whoamiResults[A_BRIDGE_URL] = BridgeResult.Success(aWhoami())
        joined(listOf(A_SPACE_ID, community, room(2)))
        botSpace(community, listOf(room(2)))
        val registry = createRegistry(store = store)
        gateway.filters.emit(listOf(SpaceRooms(A_SPACE_ID, listOf(community)), SpaceRooms(community, listOf(room(2)))))
        runCurrent()
        registry.refresh()
        settle()

        val coldGateway = FakeBridgeRoomGateway()
        val cold = DefaultBridgeRegistry(directory = directory, gateway = coldGateway, store = store, scope = backgroundScope)
        settle()
        assertThat(cold.nestedSpaceIds).containsExactly(community)
        assertThat(cold.networkFor(room(2))).isNull()
        assertThat(cold.roomsOf("whatsapp")).isEmpty()
    }

    @Test
    fun `a saved file without the nested keys still loads`() = runTest {
        val file = File(temporaryFolder.root, REGISTRY_FILE_NAME)
        file.writeText("""{"version":1,"networks":[],"hidden_room_ids":["!management:example.org"],"space_rooms":{}}""")
        val loaded = BridgeRegistryStore(file, StandardTestDispatcher(testScheduler), allowCleartext = false).load()
        assertThat(loaded).isNotNull()
        assertThat(loaded!!.nested).isEqualTo(NestedIndex())
        assertThat(loaded.hiddenRoomIds).containsExactly(A_MANAGEMENT_ROOM_ID)
    }
}
