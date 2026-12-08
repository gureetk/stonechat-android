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
        assertThat(isTrustedBridgeInfo(parseBridgeInfoEvent(event())!!.info, OWN_SERVER)).isTrue()
    }

    @Test
    fun `an event sent by someone else than the bot it names is not trusted`() {
        val spoof = parseBridgeInfoEvent(event(sender = "@admin:example.org"))!!.info
        assertThat(isTrustedBridgeInfo(spoof, OWN_SERVER)).isFalse()
    }

    @Test
    fun `a bot on another server is not trusted`() {
        val remote = parseBridgeInfoEvent(event(sender = "@whatsappbot:other.example", bridgeBot = "@whatsappbot:other.example"))!!.info
        assertThat(isTrustedBridgeInfo(remote, OWN_SERVER)).isFalse()
        // Without a known server name nothing is trusted.
        assertThat(isTrustedBridgeInfo(parseBridgeInfoEvent(event())!!.info, null)).isFalse()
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

    @Test
    fun `m bridge wins over the legacy type, and a known bot wins among state keys`() {
        val legacy = parseBridgeInfoEvent(event(type = LEGACY_BRIDGE_INFO_TYPE, protocolId = "legacy"))!!
        val current = parseBridgeInfoEvent(event(protocolId = "whatsapp"))!!
        assertThat(chooseBridgeInfo(listOf(legacy, current), OWN_SERVER, emptySet()).info?.protocolId).isEqualTo("whatsapp")
        assertThat(chooseBridgeInfo(listOf(legacy), OWN_SERVER, emptySet()).info?.protocolId).isEqualTo("legacy")

        val other = parseBridgeInfoEvent(
            event(stateKey = "a-first", sender = "@signalbot:example.org", bridgeBot = "@signalbot:example.org", protocolId = "signal")
        )!!
        val unknownBots = chooseBridgeInfo(listOf(current, other), OWN_SERVER, emptySet())
        assertThat(unknownBots.info?.protocolId).isEqualTo("signal")
        assertThat(unknownBots.info?.verified).isFalse()
        assertThat(unknownBots.severalTrusted).isTrue()
        val knownBot = chooseBridgeInfo(listOf(current, other), OWN_SERVER, setOf(bot))
        assertThat(knownBot.info?.protocolId).isEqualTo("whatsapp")
        assertThat(knownBot.info?.verified).isTrue()
    }

    @Test
    fun `only untrusted events give no info, and are counted`() {
        val spoof = parseBridgeInfoEvent(event(sender = "@admin:example.org"))!!
        val choice = chooseBridgeInfo(listOf(spoof), OWN_SERVER, setOf(bot))
        assertThat(choice.info).isNull()
        assertThat(choice.untrusted).isEqualTo(1)
    }
}
