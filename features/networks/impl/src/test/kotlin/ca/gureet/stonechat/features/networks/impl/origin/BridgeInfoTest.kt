/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.origin

import ca.gureet.stonechat.features.networks.impl.origin.BridgeInfoFixtures.BOT
import ca.gureet.stonechat.features.networks.impl.origin.BridgeInfoFixtures.OWN_SERVER
import ca.gureet.stonechat.features.networks.impl.origin.BridgeInfoFixtures.event
import ca.gureet.stonechat.features.networks.test.aNetwork
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Test

class BridgeInfoTest {
    private val bot = UserId(BOT)

    @Test
    fun `a bridgev2 event without a parent is read`() {
        val parsed = parseBridgeInfoEvent(event())!!
        assertThat(parsed.type).isEqualTo(BRIDGE_INFO_TYPE)
        assertThat(parsed.stateKey).isEqualTo("example.org/whatsapp")
        assertThat(parsed.info).isEqualTo(
            BridgeInfo(
                protocolId = "whatsapp",
                protocolName = "WhatsApp",
                protocolIconMxc = "mxc://example.org/whatsapp-icon",
                groupId = null,
                groupName = null,
                bridgeBot = bot,
                sender = bot,
            )
        )
    }

    @Test
    fun `a chat in a community carries the community as its group`() {
        val info = parseBridgeInfoEvent(event(network = "community-1"))!!.info
        assertThat(info.groupId).isEqualTo("community-1")
        assertThat(info.groupName).isEqualTo("Name of community-1")
    }

    @Test
    fun `a Discord channel in a category carries the category, the network stays the protocol`() {
        val info = parseBridgeInfoEvent(event(protocolId = "discord", protocolName = "Discord", network = "category-7"))!!.info
        assertThat(info.protocolId).isEqualTo("discord")
        assertThat(info.groupId).isEqualTo("category-7")
    }

    @Test
    fun `the legacy type is read too, other types are not`() {
        assertThat(parseBridgeInfoEvent(event(type = LEGACY_BRIDGE_INFO_TYPE))?.type).isEqualTo(LEGACY_BRIDGE_INFO_TYPE)
        assertThat(parseBridgeInfoEvent(event(type = "m.room.topic"))).isNull()
    }

    @Test
    fun `malformed events are dropped`() {
        assertThat(parseBridgeInfoEvent(event(protocolId = ""))).isNull()
        assertThat(parseBridgeInfoEvent(event(bridgeBot = "not a user id"))).isNull()
        assertThat(parseBridgeInfoEvent(event(sender = "nobody"))).isNull()
        val noProtocol = Json.parseToJsonElement(
            """{"type":"m.bridge","state_key":"k","sender":"$BOT","content":{"bridgebot":"$BOT"}}"""
        ).jsonObject
        assertThat(parseBridgeInfoEvent(noProtocol)).isNull()
        val protocolNotObject = Json.parseToJsonElement(
            """{"type":"m.bridge","state_key":"k","sender":"$BOT","content":{"bridgebot":"$BOT","protocol":"whatsapp"}}"""
        ).jsonObject
        assertThat(parseBridgeInfoEvent(protocolNotObject)).isNull()
        val noStateKey = Json.parseToJsonElement(
            """{"type":"m.bridge","sender":"$BOT","content":{"bridgebot":"$BOT","protocol":{"id":"whatsapp"}}}"""
        ).jsonObject
        assertThat(parseBridgeInfoEvent(noStateKey)).isNull()
    }

    @Test
    fun `the trust rule accepts the bot's own event on the user's server`() {
        assertThat(passesSenderRule(parseBridgeInfoEvent(event())!!.info, OWN_SERVER)).isTrue()
    }

    @Test
    fun `an event sent by someone else than the bot it names is not trusted`() {
        val spoof = parseBridgeInfoEvent(event(sender = "@admin:example.org"))!!.info
        assertThat(passesSenderRule(spoof, OWN_SERVER)).isFalse()
    }

    @Test
    fun `a bot on another server is not trusted`() {
        val remote = parseBridgeInfoEvent(event(sender = "@whatsappbot:other.example", bridgeBot = "@whatsappbot:other.example"))!!.info
        assertThat(passesSenderRule(remote, OWN_SERVER)).isFalse()
        // Without a known server name nothing is trusted.
        assertThat(passesSenderRule(parseBridgeInfoEvent(event())!!.info, null)).isFalse()
    }

    @Test
    fun `an empty protocol after cleaning is dropped`() {
        assertThat(parseBridgeInfoEvent(event(protocolId = "‮‏"))).isNull()
    }

    @Test
    fun `texts lose control and bidirectional characters and are cut to 32 characters`() {
        assertThat(cleanBridgeText("Whats‮App\u0000\u0007")).isEqualTo("WhatsApp")
        assertThat(cleanBridgeText("  padded  ")).isEqualTo("padded")
        assertThat(cleanBridgeText("x".repeat(40))).hasLength(MAX_BRIDGE_TEXT_LENGTH)
        // A character outside the basic plane counts once and is never cut in half.
        val text = "😀".repeat(40)
        val cleaned = cleanBridgeText(text)
        assertThat(cleaned.codePointCount(0, cleaned.length)).isEqualTo(MAX_BRIDGE_TEXT_LENGTH)
        assertThat(cleanBridgeText("a\uD800b")).isEqualTo("ab")
    }

    @Test
    fun `an icon must be a short mxc URL`() {
        assertThat(cleanIconUrl("mxc://example.org/abc")).isEqualTo("mxc://example.org/abc")
        assertThat(cleanIconUrl("https://example.org/icon.png")).isNull()
        assertThat(cleanIconUrl("mxc://")).isNull()
        assertThat(cleanIconUrl("mxc://example.org/" + "a".repeat(MAX_ICON_URL_LENGTH))).isNull()
        assertThat(cleanIconUrl("mxc://example.org/a b")).isNull()
        assertThat(parseBridgeInfoEvent(event(protocolIcon = "https://example.org/x.png"))!!.info.protocolIconMxc).isNull()
    }

    private val whatsapp = aNetwork(networkId = "whatsapp", botUserId = bot)
    private val dummyBot = "@dummybot:example.org"
    private val dummy = aNetwork(bridgeUrl = "https://bridges.example.org/dummy", networkId = "dummy", name = "Dummy", botUserId = UserId(dummyBot))
        .copy(bridgeType = "beeper.com/dummy")
    private val networks = listOf(whatsapp, dummy)

    @Test
    fun `candidates put m bridge before the legacy type, then go by state key, each content once`() {
        val legacy = parseBridgeInfoEvent(event(type = LEGACY_BRIDGE_INFO_TYPE, protocolId = "legacy"))!!
        val current = parseBridgeInfoEvent(event(protocolId = "whatsapp"))!!
        val sameAsCurrent = parseBridgeInfoEvent(event(type = LEGACY_BRIDGE_INFO_TYPE, protocolId = "whatsapp"))!!
        val other = parseBridgeInfoEvent(
            event(stateKey = "a-first", sender = "@signalbot:example.org", bridgeBot = "@signalbot:example.org", protocolId = "signal")
        )!!
        val choice = chooseBridgeInfo(listOf(legacy, sameAsCurrent, current, other), OWN_SERVER)
        assertThat(choice.candidates.map { it.protocolId }).containsExactly("signal", "whatsapp", "legacy").inOrder()
        assertThat(choice.severalTrusted).isTrue()
        assertThat(choice.untrusted).isEqualTo(0)
        // At most MAX_BRIDGE_INFO_CANDIDATES, from as many bots.
        val many = (1..MAX_BRIDGE_INFO_CANDIDATES + 2).map {
            parseBridgeInfoEvent(event(stateKey = "k$it", sender = "@bot$it:example.org", bridgeBot = "@bot$it:example.org", protocolId = "p$it"))!!
        }
        assertThat(chooseBridgeInfo(many, OWN_SERVER).candidates).hasSize(MAX_BRIDGE_INFO_CANDIDATES)
    }

    @Test
    fun `a user naming themself as the bot in many state keys cannot push the real bot's event out`() {
        val selfNamed = (1..10).map {
            parseBridgeInfoEvent(event(stateKey = "a$it", sender = "@mallory:example.org", bridgeBot = "@mallory:example.org", protocolId = "p$it"))!!
        }
        val real = parseBridgeInfoEvent(event(stateKey = "z", protocolId = "whatsapp"))!!
        val choice = chooseBridgeInfo(selfNamed + real, OWN_SERVER)
        // One per bot and type: Mallory keeps one, the real bot's event stays, and it labels the room.
        assertThat(choice.candidates.count { it.bridgeBot == UserId("@mallory:example.org") }).isEqualTo(1)
        assertThat(labelOf(choice.candidates, OWN_SERVER, networks)?.second?.networkId).isEqualTo("whatsapp")
    }

    @Test
    fun `only untrusted events give no candidate, and are counted`() {
        val spoof = parseBridgeInfoEvent(event(sender = "@admin:example.org"))!!
        val choice = chooseBridgeInfo(listOf(spoof), OWN_SERVER)
        assertThat(choice.candidates).isEmpty()
        assertThat(choice.untrusted).isEqualTo(1)
    }

    @Test
    fun `the bot of a registry network labels the room with that network, by network ID or bridge type`() {
        val info = parseBridgeInfoEvent(event())!!.info
        assertThat(trustedNetworkOf(info, OWN_SERVER, networks)).isEqualTo(whatsapp)
        val dummyInfo = parseBridgeInfoEvent(event(sender = dummyBot, bridgeBot = dummyBot, protocolId = "beeper.com/dummy"))!!.info
        assertThat(trustedNetworkOf(dummyInfo, OWN_SERVER, networks)).isEqualTo(dummy)
        // Without the registry (not loaded yet), nothing is labelled.
        assertThat(trustedNetworkOf(info, OWN_SERVER, emptyList())).isNull()
    }

    @Test
    fun `a local user who names themself as bridgebot labels nothing, whatever protocol they claim`() {
        // Sender and bot match and are on the user's own server: the first half of the rule passes...
        val claimsWhatsapp = parseBridgeInfoEvent(event(sender = "@mallory:example.org", bridgeBot = "@mallory:example.org"))!!.info
        assertThat(passesSenderRule(claimsWhatsapp, OWN_SERVER)).isTrue()
        // ...but mallory is no network's bot: no known network's badge, and no network of their own.
        assertThat(trustedNetworkOf(claimsWhatsapp, OWN_SERVER, networks)).isNull()
        val claimsNew = parseBridgeInfoEvent(
            event(sender = "@mallory:example.org", bridgeBot = "@mallory:example.org", protocolId = "fake", protocolName = "WhatsApp")
        )!!.info
        assertThat(trustedNetworkOf(claimsNew, OWN_SERVER, networks)).isNull()
    }

    @Test
    fun `a network's bot claiming another network's protocol labels nothing`() {
        val info = parseBridgeInfoEvent(event(protocolId = "beeper.com/dummy"))!!.info
        assertThat(trustedNetworkOf(info, OWN_SERVER, networks)).isNull()
    }

    @Test
    fun `the registry check never skips the first half of the rule`() {
        // A cached or tampered entry whose sender is not its bot, or whose bot is on another server, labels nothing.
        val spoof = parseBridgeInfoEvent(event(sender = "@admin:example.org"))!!.info
        assertThat(trustedNetworkOf(spoof, OWN_SERVER, networks)).isNull()
        val remoteBot = UserId("@whatsappbot:other.example")
        val remote = parseBridgeInfoEvent(event(sender = remoteBot.value, bridgeBot = remoteBot.value))!!.info
        assertThat(trustedNetworkOf(remote, OWN_SERVER, listOf(whatsapp.copy(botUserId = remoteBot)))).isNull()
    }

    @Test
    fun `an unknown bot's m bridge does not hide a known bot's legacy event`() {
        val mallory = parseBridgeInfoEvent(event(sender = "@mallory:example.org", bridgeBot = "@mallory:example.org", protocolId = "fake"))!!
        val real = parseBridgeInfoEvent(event(type = LEGACY_BRIDGE_INFO_TYPE, stateKey = "z-last"))!!
        val candidates = chooseBridgeInfo(listOf(mallory, real), OWN_SERVER).candidates
        assertThat(candidates.first().protocolId).isEqualTo("fake")
        val label = labelOf(candidates, OWN_SERVER, networks)
        assertThat(label?.first).isEqualTo(real.info)
        assertThat(label?.second).isEqualTo(whatsapp)
    }

    @Test
    fun `no-break and other space characters are trimmed, so a text of only those is empty`() {
        assertThat(cleanBridgeText("\u00A0\u2007\u202F")).isEmpty()
        assertThat(cleanBridgeText("\u00A0WhatsApp\u202F\u2007")).isEqualTo("WhatsApp")
        assertThat(cleanBridgeText("\u3000WhatsApp\u3000")).isEqualTo("WhatsApp")
        assertThat(parseBridgeInfoEvent(event(protocolId = "\u00A0\u00A0"))).isNull()
        assertThat(parseBridgeInfoEvent(event(protocolName = "\u00A0"))!!.info.protocolName).isNull()
    }

    @Test
    fun `an icon URL is checked by code point`() {
        // U+E0001 (LANGUAGE TAG) is a format character outside the basic plane: two chars in a String.
        assertThat(cleanIconUrl("mxc://example.org/a" + String(Character.toChars(0xE0001)))).isNull()
        assertThat(cleanIconUrl("mxc://example.org/a\u200Db")).isNull()
        assertThat(cleanIconUrl("mxc://example.org/a\u00A0b")).isNull()
        assertThat(cleanIconUrl("mxc://example.org/a\uD800")).isNull()
    }
}
