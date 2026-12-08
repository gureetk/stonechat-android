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
import ca.gureet.stonechat.features.networks.impl.registry.FakeBridgeRoomGateway
import ca.gureet.stonechat.features.networks.impl.registry.RoomMembership
import ca.gureet.stonechat.features.networks.test.FakeBridgeRegistry
import ca.gureet.stonechat.features.networks.test.aNetwork
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DefaultRoomOriginsTest {
    private val bot = UserId("@whatsappbot:example.org")
    private val whatsapp = NetworkBadge("whatsapp", "WhatsApp", "mxc://example.org/wa")
    private val gateway = FakeBridgeRoomGateway()
    private val registry = FakeBridgeRegistry(networks = listOf(aNetwork()))
    private val store = OriginStore(file = null)
    private val manual = ManualTagStore(file = null)
    private val asked = mutableListOf<RoomId>()
    private var answer: (RoomId) -> StateAnswer = { StateAnswer.Events(listOf(BridgeInfoFixtures.event())) }

    private fun room(n: Int) = RoomId("!room$n:example.org")

    private fun info(protocolId: String = "whatsapp", name: String = "WhatsApp") =
        BridgeInfo(protocolId, name, null, null, null, bot, bot)

    private fun TestScope.origins(config: OriginsConfig = OriginsConfig(pauseMs = 10)) = DefaultRoomOrigins(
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
        val origins = origins()
        registry.roomBadges.value = mapOf(room(1) to whatsapp)
        store.put(room(1), OriginCheck(info("telegram", "Telegram"), 0, Long.MAX_VALUE))
        store.put(room(2), OriginCheck(info("telegram", "Telegram"), 0, Long.MAX_VALUE))
        store.put(room(3), OriginCheck(info("telegram", "Telegram"), 0, Long.MAX_VALUE))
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
        store.put(room(1), OriginCheck(info("whatsapp", "Not the real name"), 0, Long.MAX_VALUE))
        runCurrent()
        assertThat(origins.badges.value[room(1)]?.name).isEqualTo("WhatsApp")
    }

    @Test
    fun `chips list the networks with a login, then other networks with a room`() = runTest {
        registry.networks.value = listOf(
            aNetwork(networkId = "whatsapp", name = "WhatsApp"),
            aNetwork(bridgeUrl = "https://bridges.example.org/signal", networkId = "signal", name = "Signal", logins = emptyList()),
        )
        val origins = origins()
        store.put(room(1), OriginCheck(info("telegram", "Telegram"), 0, Long.MAX_VALUE))
        // A tag to a network known only from bridge info.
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
        store.put(room(2), OriginCheck(info(), 0, Long.MAX_VALUE))
        origins.setManual(room(3), ManualTag.Network("whatsapp"))
        origins.setManual(room(4), ManualTag.None)
        store.put(room(4), OriginCheck(info(), 0, Long.MAX_VALUE))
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
        assertThat(store.check(none)?.info).isNull()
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
    fun `five failures in a row stop the requests for this run, and failures are not cached`() = runTest {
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
            found = mapOf(room(1) to info("beeper.com/dummy", "Dummy bridge"), room(2) to info("telegram", "Telegram")),
            manual = emptyMap(),
        )
        assertThat(result.badges[room(1)]).isEqualTo(NetworkBadge("dummy", "Dummy", null))
        assertThat(result.badges[room(2)]?.networkId).isEqualTo("telegram")
        assertThat(result.networks.map { it.networkId }).containsExactly("dummy", "telegram").inOrder()
    }

    @Test
    fun `the tree and the bridge info disagreeing is counted, the tree wins`() {
        val result = combineOrigins(
            tree = mapOf(room(1) to whatsapp),
            registryNetworks = listOf(aNetwork()),
            found = mapOf(room(1) to info("telegram", "Telegram")),
            manual = emptyMap(),
        )
        assertThat(result.disagreements).isEqualTo(1)
        assertThat(result.badges[room(1)]).isEqualTo(whatsapp)
        assertThat(result.sources[room(1)]).isEqualTo(OriginSource.TREE)
    }
}
