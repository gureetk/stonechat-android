/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.origin

import ca.gureet.stonechat.features.networks.api.ManualTag
import ca.gureet.stonechat.features.networks.api.NetworkBadge
import ca.gureet.stonechat.features.networks.api.OriginSource
import ca.gureet.stonechat.features.networks.impl.persist.SmallJsonFile
import ca.gureet.stonechat.features.networks.impl.registry.FakeBridgeRoomGateway
import ca.gureet.stonechat.features.networks.impl.registry.RoomMembership
import ca.gureet.stonechat.features.networks.test.FakeBridgeRegistry
import ca.gureet.stonechat.features.networks.test.aNetwork
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultRoomOriginsTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val bot = UserId("@whatsappbot:example.org")
    private val telegramBot = UserId("@telegrambot:example.org")
    private val whatsapp = NetworkBadge("whatsapp", "WhatsApp", "mxc://example.org/wa")

    /** A network the registry knows with no login: its chats can be found by bridge info only. */
    private val telegramNetwork = aNetwork(
        bridgeUrl = "https://bridges.example.org/telegram",
        networkId = "telegram",
        name = "Telegram",
        logins = emptyList(),
        botUserId = telegramBot,
    )
    private val gateway = FakeBridgeRoomGateway()
    private val registry = FakeBridgeRegistry(networks = listOf(aNetwork()))
    private val store = OriginStore(file = null)
    private var manual = ManualTagStore(file = null)
    private val asked = mutableListOf<RoomId>()
    private var answer: suspend (RoomId) -> StateAnswer = { StateAnswer.Events(listOf(BridgeInfoFixtures.event())) }

    private fun room(n: Int) = RoomId("!room$n:example.org")

    private fun info(protocolId: String = "whatsapp", name: String = "WhatsApp", bridgeBot: UserId = bot) =
        BridgeInfo(protocolId, name, null, null, null, bridgeBot, bridgeBot)

    private fun telegramInfo() = info("telegram", "Telegram", telegramBot)

    private fun found(vararg infos: BridgeInfo) = OriginCheck(infos.toList(), 0, Long.MAX_VALUE)

    private fun TestScope.origins(
        config: OriginsConfig = OriginsConfig(pauseMs = 10),
        scope: CoroutineScope = backgroundScope,
    ) = DefaultRoomOrigins(
        registry = registry,
        gateway = gateway,
        reader = { roomId ->
            asked += roomId
            answer(roomId)
        },
        store = store,
        manual = manual,
        ownServerName = "example.org",
        scope = scope,
        config = config,
        clock = { testScheduler.currentTime + 1_000_000 },
    ).also { runCurrent() }

    /**
     * The worker runs in backgroundScope, and advanceUntilIdle() does not wait for background work with delays (the pause
     * between requests), so advance the clock by more than the longest wait instead.
     */
    private fun TestScope.settle() {
        testScheduler.advanceTimeBy(70_000)
        testScheduler.runCurrent()
    }

    /** A joined chat of the user's server, as the bridges make them. */
    private fun bridgedRoom(n: Int, creator: String = "@whatsappbot:example.org"): RoomId {
        val roomId = room(n)
        gateway.memberships[roomId] = RoomMembership.JOINED
        gateway.notSpaces += roomId
        gateway.creatorsOf[roomId] = setOf(UserId(creator))
        return roomId
    }

    @Test
    fun `the manual tag wins over the tree, which wins over the bridge info`() = runTest {
        registry.networks.value = listOf(aNetwork(), telegramNetwork)
        val origins = origins()
        registry.roomBadges.value = mapOf(room(1) to whatsapp)
        store.put(room(1), found(telegramInfo()))
        store.put(room(2), found(telegramInfo()))
        store.put(room(3), found(telegramInfo()))
        origins.setManual(room(3), ManualTag.Network("whatsapp"))
        runCurrent()
        assertThat(origins.badges.value[room(1)]?.networkId).isEqualTo("whatsapp")
        assertThat(origins.sourceOf(room(1))).isEqualTo(OriginSource.TREE)
        assertThat(origins.badges.value[room(2)]?.networkId).isEqualTo("telegram")
        assertThat(origins.sourceOf(room(2))).isEqualTo(OriginSource.BRIDGE_INFO)
        assertThat(origins.badges.value[room(3)]?.networkId).isEqualTo("whatsapp")
        assertThat(origins.sourceOf(room(3))).isEqualTo(OriginSource.MANUAL)
        assertThat(origins.manualTagOf(room(3))).isEqualTo(ManualTag.Network("whatsapp"))
    }

    @Test
    fun `a manual none removes a detected badge`() = runTest {
        val origins = origins()
        registry.roomBadges.value = mapOf(room(1) to whatsapp)
        origins.setManual(room(1), ManualTag.None)
        runCurrent()
        assertThat(origins.badges.value).doesNotContainKey(room(1))
        assertThat(origins.sourceOf(room(1))).isNull()
        assertThat(origins.manualTagOf(room(1))).isEqualTo(ManualTag.None)
    }

    @Test
    fun `a network the registry knows keeps the registry's name and icon`() = runTest {
        val origins = origins()
        store.put(room(1), found(info("whatsapp", "Not the real name")))
        runCurrent()
        assertThat(origins.badges.value[room(1)]?.name).isEqualTo("WhatsApp")
    }

    @Test
    fun `chips list the networks with a login, then other networks with a room`() = runTest {
        registry.networks.value = listOf(
            aNetwork(networkId = "whatsapp", name = "WhatsApp"),
            aNetwork(bridgeUrl = "https://bridges.example.org/signal", networkId = "signal", name = "Signal", logins = emptyList()),
            telegramNetwork,
        )
        val origins = origins()
        // Telegram has no login but a chat found by bridge info; Signal has neither and gets no chip.
        store.put(room(1), found(telegramInfo()))
        // A tag to a network with a room, and to one known nowhere else.
        origins.setManual(room(2), ManualTag.Network("telegram"))
        origins.setManual(room(3), ManualTag.Network("discord"))
        runCurrent()
        assertThat(origins.networks.value.map { it.networkId }).containsExactly("whatsapp", "discord", "telegram").inOrder()
        assertThat(origins.networks.value.first { it.networkId == "telegram" }.name).isEqualTo("Telegram")
    }

    @Test
    fun `roomsOf covers every source`() = runTest {
        val origins = origins()
        registry.roomBadges.value = mapOf(room(1) to whatsapp)
        store.put(room(2), found(info()))
        origins.setManual(room(3), ManualTag.Network("whatsapp"))
        origins.setManual(room(4), ManualTag.None)
        store.put(room(4), found(info()))
        runCurrent()
        assertThat(origins.roomsOf("whatsapp")).containsExactly(room(1), room(2), room(3))
    }

    @Test
    fun `resolve asks about joined chats of the user's server only, and stores the answer`() = runTest {
        val origins = origins()
        val chat = bridgedRoom(1)
        val ghostMade = bridgedRoom(2, creator = "@whatsapp_123:example.org")
        val unknownCreators = bridgedRoom(3).also { gateway.creatorsOf.remove(it) }
        val otherServer = bridgedRoom(4, creator = "@someone:other.example")
        val space = bridgedRoom(5).also { gateway.notSpaces -= it; gateway.spaces += it }
        val invited = bridgedRoom(6).also { gateway.memberships[it] = RoomMembership.INVITED }
        val treeLabelled = bridgedRoom(7)
        registry.roomBadges.value = mapOf(treeLabelled to whatsapp)
        val tagged = bridgedRoom(8)
        origins.setManual(tagged, ManualTag.None)
        runCurrent()

        origins.resolve(listOf(chat, ghostMade, unknownCreators, otherServer, space, invited, treeLabelled, tagged))
        settle()
        assertThat(asked).containsExactly(chat, ghostMade, unknownCreators)
        assertThat(origins.skippedByCreatorsCount).isEqualTo(1)
        assertThat(origins.requestCount).isEqualTo(3)
        assertThat(origins.sourceOf(chat)).isEqualTo(OriginSource.BRIDGE_INFO)
        assertThat(origins.badges.value[chat]).isEqualTo(NetworkBadge("whatsapp", "WhatsApp", null))
    }

    @Test
    fun `a room checked recently is not asked again`() = runTest {
        val origins = origins()
        val found = bridgedRoom(1)
        val none = bridgedRoom(2)
        answer = { if (it == none) StateAnswer.Events(emptyList()) else StateAnswer.Events(listOf(BridgeInfoFixtures.event())) }
        origins.resolve(listOf(found, none))
        settle()
        origins.resolve(listOf(found, none))
        settle()
        assertThat(asked).containsExactly(found, none)
        assertThat(store.check(none)?.candidates).isEmpty()
    }

    @Test
    fun `an untrusted event gives no badge`() = runTest {
        val origins = origins()
        val spoof = bridgedRoom(1, creator = "@admin:example.org")
        answer = { StateAnswer.Events(listOf(BridgeInfoFixtures.event(sender = "@admin:example.org"))) }
        origins.resolve(listOf(spoof))
        settle()
        assertThat(asked).containsExactly(spoof)
        assertThat(origins.badges.value).doesNotContainKey(spoof)
        assertThat(store.check(spoof)).isNotNull()
    }

    @Test
    fun `detect again forgets the tag and the cached answer and asks again`() = runTest {
        val origins = origins()
        val chat = bridgedRoom(1)
        origins.resolve(listOf(chat))
        settle()
        origins.setManual(chat, ManualTag.None)
        runCurrent()
        assertThat(origins.badges.value).doesNotContainKey(chat)

        origins.detectAgain(chat)
        settle()
        assertThat(origins.manualTagOf(chat)).isNull()
        assertThat(asked).containsExactly(chat, chat)
        assertThat(origins.sourceOf(chat)).isEqualTo(OriginSource.BRIDGE_INFO)
    }

    @Test
    fun `five failures in a row pause the requests, failures are not cached, and requests go on after the pause`() = runTest {
        val origins = origins()
        answer = { StateAnswer.Failed(500) }
        val rooms = (1..8).map { bridgedRoom(it) }
        origins.resolve(rooms)
        settle()
        // Two run at once, so one more may be in flight when the fifth fails.
        assertThat(asked.size).isIn(5..6)
        rooms.forEach { assertThat(store.check(it)).isNull() }
        val before = asked.size
        origins.resolve(rooms)
        settle()
        assertThat(asked.size).isEqualTo(before)
        // The first pause is 5 minutes (second M7 audit: no longer a stop for the whole run).
        answer = { StateAnswer.Events(listOf(BridgeInfoFixtures.event())) }
        testScheduler.advanceTimeBy(5 * 60_000L)
        settle()
        rooms.forEach { assertThat(store.check(it)).isNotNull() }
    }

    @Test
    fun `pauses in a row grow, and detect again ends a pause`() = runTest {
        val origins = origins(OriginsConfig(pauseMs = 10, maxFailuresInRow = 2))
        answer = { StateAnswer.Failed(null) }
        val rooms = (1..20).map { bridgedRoom(it) }
        origins.resolve(rooms)
        settle()
        val first = asked.size
        testScheduler.advanceTimeBy(5 * 60_000L)
        settle()
        val second = asked.size
        assertThat(second).isGreaterThan(first)
        // The second pause is 10 minutes: 5 minutes on, nothing more was asked.
        testScheduler.advanceTimeBy(5 * 60_000L)
        settle()
        assertThat(asked.size).isEqualTo(second)
        // The user asks: the pause ends at once.
        answer = { StateAnswer.Events(listOf(BridgeInfoFixtures.event())) }
        origins.detectAgain(rooms.last())
        settle()
        assertThat(store.check(rooms.last())).isNotNull()
    }

    @Test
    fun `a request that cannot be sent stops the requests for the run`() = runTest {
        val origins = origins()
        answer = { StateAnswer.NotSent }
        val rooms = (1..4).map { bridgedRoom(it) }
        origins.resolve(rooms)
        settle()
        val before = asked.size
        assertThat(before).isIn(1..2)
        answer = { StateAnswer.Events(listOf(BridgeInfoFixtures.event())) }
        testScheduler.advanceTimeBy(2 * 60 * 60_000L)
        origins.resolve(rooms)
        settle()
        assertThat(asked.size).isEqualTo(before)
    }

    @Test
    fun `403 is a none for a day, too large is skipped for the run without a cache entry`() = runTest {
        val origins = origins()
        val forbidden = bridgedRoom(1)
        val large = bridgedRoom(2)
        answer = { if (it == forbidden) StateAnswer.NotReadable else StateAnswer.TooLarge }
        origins.resolve(listOf(forbidden, large))
        settle()
        val check = store.check(forbidden)!!
        assertThat(check.expiresAtMs - check.checkedAtMs).isEqualTo(NOT_READABLE_TTL.inWholeMilliseconds)
        assertThat(store.check(large)).isNull()
        origins.resolve(listOf(forbidden, large))
        settle()
        assertThat(asked).containsExactly(forbidden, large)
    }

    @Test
    fun `429 waits for retry_after and then asks again`() = runTest {
        val origins = origins()
        val chat = bridgedRoom(1)
        var calls = 0
        answer = {
            calls++
            if (calls == 1) StateAnswer.RateLimited(retryAfterMs = 4_000) else StateAnswer.Events(listOf(BridgeInfoFixtures.event()))
        }
        origins.resolve(listOf(chat))
        runCurrent()
        assertThat(asked).hasSize(1)
        testScheduler.advanceTimeBy(3_000)
        runCurrent()
        assertThat(asked).hasSize(1)
        settle()
        assertThat(asked).hasSize(2)
        assertThat(origins.sourceOf(chat)).isEqualTo(OriginSource.BRIDGE_INFO)
    }

    @Test
    fun `a protocol ID equal to a network's bridge type means that network`() {
        // The rig's dummybridge: whoami's network_id is "dummy", the bridge info's protocol.id is "beeper.com/dummy".
        val result = combineOrigins(
            tree = emptyMap(),
            registryNetworks = listOf(aNetwork(networkId = "dummy", name = "Dummy").copy(bridgeType = "beeper.com/dummy")),
            found = mapOf(room(1) to listOf(info("beeper.com/dummy", "Dummy bridge")), room(2) to listOf(telegramInfo())),
            manual = emptyMap(),
            ownServerName = "example.org",
        )
        assertThat(result.badges[room(1)]).isEqualTo(NetworkBadge("dummy", "Dummy", null))
        // No network in the registry has the Telegram bot: no badge, no chip.
        assertThat(result.badges).doesNotContainKey(room(2))
        assertThat(result.networks.map { it.networkId }).containsExactly("dummy")
    }

    @Test
    fun `a local user who names themself as bridgebot gets no badge and no chip`() {
        val mallory = UserId("@mallory:example.org")
        val result = combineOrigins(
            tree = emptyMap(),
            registryNetworks = listOf(aNetwork()),
            found = mapOf(
                room(1) to listOf(info("whatsapp", "WhatsApp", mallory)),
                room(2) to listOf(info("fake", "WhatsApp", mallory)),
            ),
            manual = emptyMap(),
            ownServerName = "example.org",
        )
        assertThat(result.badges).isEmpty()
        assertThat(result.networks.map { it.networkId }).containsExactly("whatsapp")
    }

    @Test
    fun `bridge info is checked against the registry as it is now, so a registry that loads late still counts`() = runTest {
        registry.networks.value = emptyList()
        val origins = origins()
        store.put(room(1), found(info()))
        runCurrent()
        assertThat(origins.badges.value).isEmpty()
        registry.networks.value = listOf(aNetwork())
        runCurrent()
        assertThat(origins.badges.value[room(1)]?.networkId).isEqualTo("whatsapp")
        // And a bridge that goes away takes its bridge info badges with it.
        registry.networks.value = emptyList()
        runCurrent()
        assertThat(origins.badges.value).isEmpty()
    }

    @Test
    fun `a room asked about now is not asked again while its request runs`() = runTest {
        val gate = CompletableDeferred<Unit>()
        answer = { roomId ->
            if (roomId == room(1)) gate.await()
            StateAnswer.Events(listOf(BridgeInfoFixtures.event()))
        }
        val origins = origins()
        val rooms = (1..3).map { bridgedRoom(it) }
        origins.resolve(rooms.take(1))
        runCurrent()
        assertThat(asked).containsExactly(room(1))
        // A small scroll: the same room comes back while its request still runs.
        origins.resolve(rooms)
        settle()
        assertThat(asked).containsExactly(room(1), room(2), room(3))
        gate.complete(Unit)
        settle()
        assertThat(asked).containsExactly(room(1), room(2), room(3))
        assertThat(origins.sourceOf(room(1))).isEqualTo(OriginSource.BRIDGE_INFO)
    }

    @Test
    fun `a 429 pauses every slot, not only its own`() = runTest {
        var limited = false
        answer = { roomId ->
            if (roomId == room(1) && !limited) {
                limited = true
                StateAnswer.RateLimited(retryAfterMs = 5_000)
            } else {
                StateAnswer.Events(listOf(BridgeInfoFixtures.event()))
            }
        }
        val origins = origins()
        origins.resolve((1..4).map { bridgedRoom(it) })
        runCurrent()
        testScheduler.advanceTimeBy(4_000)
        runCurrent()
        assertThat(asked).containsExactly(room(1))
        settle()
        assertThat(asked.count { it == room(1) }).isEqualTo(2)
        assertThat(asked).containsAtLeast(room(2), room(3), room(4))
    }

    @Test
    fun `a 429 with no wait still waits a second`() = runTest {
        var calls = 0
        answer = { if (++calls == 1) StateAnswer.RateLimited(retryAfterMs = 0) else StateAnswer.Events(emptyList()) }
        val origins = origins()
        origins.resolve(listOf(bridgedRoom(1)))
        runCurrent()
        testScheduler.advanceTimeBy(900)
        runCurrent()
        assertThat(asked).hasSize(1)
        settle()
        assertThat(asked).hasSize(2)
    }

    @Test
    fun `429 answers in a row pause the requests, which then go on`() = runTest {
        answer = { StateAnswer.RateLimited(retryAfterMs = 0) }
        val origins = origins(OriginsConfig(pauseMs = 10, maxRateLimitsInRow = 3))
        val rooms = (1..4).map { bridgedRoom(it) }
        origins.resolve(rooms)
        settle()
        settle()
        assertThat(asked).hasSize(3)
        origins.resolve(rooms)
        settle()
        assertThat(asked).hasSize(3)
        answer = { StateAnswer.Events(listOf(BridgeInfoFixtures.event())) }
        testScheduler.advanceTimeBy(5 * 60_000L)
        settle()
        rooms.forEach { assertThat(store.check(it)).isNotNull() }
    }

    @Test
    fun `rooms that need no request cost no pause`() = runTest {
        val origins = origins(OriginsConfig(pauseMs = 300))
        val known = (1..20).map { bridgedRoom(it).also { room -> store.put(room, found(info())) } }
        val fresh = bridgedRoom(21)
        origins.resolve(known + fresh)
        // No virtual time passes: 20 cached rooms are passed over at once.
        runCurrent()
        assertThat(asked).containsExactly(fresh)
    }

    @Test
    fun `nothing is asked before the manual tags have loaded`() = runTest {
        val file = File(temporaryFolder.root, MANUAL_TAGS_FILE_NAME)
        file.writeText("""{"version":1,"tags":[{"room":"!room1:example.org","none":true}]}""")
        // The file is read on another dispatcher, so the load is still running when the worker starts.
        manual = ManualTagStore(SmallJsonFile(file, ManualTagsFileDto.serializer(), StandardTestDispatcher(testScheduler)))
        val tagged = bridgedRoom(1)
        val origins = DefaultRoomOrigins(
            registry = registry,
            gateway = gateway,
            reader = { roomId ->
                asked += roomId
                answer(roomId)
            },
            store = store,
            manual = manual,
            ownServerName = "example.org",
            scope = backgroundScope,
            config = OriginsConfig(pauseMs = 10),
            clock = { testScheduler.currentTime + 1_000_000 },
        )
        origins.resolve(listOf(tagged))
        settle()
        assertThat(asked).isEmpty()
        assertThat(origins.manualTagOf(tagged)).isEqualTo(ManualTag.None)
    }

    @Test
    fun `a room ID the client refuses is skipped for the run and does not stop the others`() = runTest {
        answer = { if (it == room(1)) StateAnswer.Refused else StateAnswer.Events(emptyList()) }
        val origins = origins()
        val rooms = (1..3).map { bridgedRoom(it) }
        origins.resolve(rooms)
        settle()
        assertThat(asked).containsExactly(room(1), room(2), room(3))
        assertThat(origins.requestCount).isEqualTo(2)
        assertThat(store.check(room(1))).isNull()
        origins.resolve(rooms)
        settle()
        assertThat(asked).hasSize(3)
    }

    @Test
    fun `cancelling the session scope stops queued requests`() = runTest {
        val session = CoroutineScope(backgroundScope.coroutineContext + Job())
        val origins = origins(OriginsConfig(pauseMs = 1_000), scope = session)
        origins.resolve((1..6).map { bridgedRoom(it) })
        runCurrent()
        assertThat(asked).hasSize(2)
        session.cancel()
        settle()
        assertThat(asked).hasSize(2)
    }

    @Test
    fun `the tree and the bridge info disagreeing is counted, the tree wins`() {
        val result = combineOrigins(
            tree = mapOf(room(1) to whatsapp),
            registryNetworks = listOf(aNetwork(), telegramNetwork),
            found = mapOf(room(1) to listOf(telegramInfo())),
            manual = emptyMap(),
            ownServerName = "example.org",
        )
        assertThat(result.disagreements).isEqualTo(1)
        assertThat(result.badges[room(1)]).isEqualTo(whatsapp)
        assertThat(result.sources[room(1)]).isEqualTo(OriginSource.TREE)
    }
}
