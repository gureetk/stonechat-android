/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.origin

import ca.gureet.stonechat.features.networks.api.Network
import ca.gureet.stonechat.features.networks.impl.client.toUserIdOrNull
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The two event types mautrix bridges put their bridge info in. bridgev2 sends both with the same content. */
internal const val BRIDGE_INFO_TYPE = "m.bridge"
internal const val LEGACY_BRIDGE_INFO_TYPE = "uk.half-shot.bridge"

internal const val MAX_BRIDGE_TEXT_LENGTH = 32
internal const val MAX_ICON_URL_LENGTH = 512

/** Bridge info events kept for one room: one per bot and type ([chooseBridgeInfo]), and at most this many. */
internal const val MAX_BRIDGE_INFO_CANDIDATES = 8

/**
 * What a room's bridge info event says, after [parseBridgeInfoEvent] cleaned it. Shapes read in mautrix-go
 * `bridgev2/portal.go` (`getBridgeInfo`): `protocol` is the network, `network` is the chat's parent portal (a WhatsApp
 * community, a Discord category), present only when the chat has a parent.
 */
internal data class BridgeInfo(
    /**
     * `protocol.id`: names the network. bridgev2 puts its bridge type here (the rig's bridge: `beeper.com/dummy`), which
     * can differ from `whoami`'s `network_id` (`dummy`); [trustedNetworkOf] accepts either.
     */
    val protocolId: String,
    val protocolName: String?,
    val protocolIconMxc: String?,
    /** `network.id`: the chat's parent on the remote network. */
    val groupId: String?,
    val groupName: String?,
    /** `content.bridgebot`. */
    val bridgeBot: UserId,
    /** The event's sender. */
    val sender: UserId,
)

/** One bridge info state event as read from the room's state, before the trust rule. */
internal data class BridgeInfoEvent(
    val type: String,
    val stateKey: String,
    val info: BridgeInfo,
)

/**
 * Reads one state event of type [BRIDGE_INFO_TYPE] or [LEGACY_BRIDGE_INFO_TYPE]. Null when it is another type, or
 * when the sender, `bridgebot` or `protocol.id` is missing or malformed. Every text is cleaned with [cleanBridgeText];
 * an icon that is not an `mxc://` URL of at most [MAX_ICON_URL_LENGTH] characters is dropped.
 */
internal fun parseBridgeInfoEvent(event: JsonObject): BridgeInfoEvent? {
    val type = event.string("type") ?: return null
    if (type != BRIDGE_INFO_TYPE && type != LEGACY_BRIDGE_INFO_TYPE) return null
    val stateKey = event.string("state_key") ?: return null
    val sender = event.string("sender")?.toUserIdOrNull() ?: return null
    val content = event["content"] as? JsonObject ?: return null
    val bot = content.string("bridgebot")?.toUserIdOrNull() ?: return null
    val protocol = content["protocol"] as? JsonObject ?: return null
    val protocolId = protocol.string("id")?.let(::cleanBridgeText)?.takeIf { it.isNotEmpty() } ?: return null
    val network = content["network"] as? JsonObject
    return BridgeInfoEvent(
        type = type,
        stateKey = stateKey,
        info = BridgeInfo(
            protocolId = protocolId,
            protocolName = protocol.string("displayname")?.let(::cleanBridgeText)?.takeIf { it.isNotEmpty() },
            protocolIconMxc = protocol.string("avatar_url")?.let(::cleanIconUrl),
            groupId = network?.string("id")?.let(::cleanBridgeText)?.takeIf { it.isNotEmpty() },
            groupName = network?.string("displayname")?.let(::cleanBridgeText)?.takeIf { it.isNotEmpty() },
            bridgeBot = bot,
            sender = sender,
        ),
    )
}

/**
 * The first half of the trust rule (M7 brief, decision 5), checked when the room's state is read. Anyone with the power
 * to send state in a room can write a bridge info event that names any bot, so an event is kept only when:
 * (a) its sender is the bot it names (`content.bridgebot`): only that bot, or the homeserver admin, can send as it,
 * (b) that bot is on the user's own server [ownServerName],
 * (c) `protocol.id` is not empty (already enforced by [parseBridgeInfoEvent]).
 * This alone is not enough: on a server with other users, any of them can name themself as `bridgebot` in their own
 * room. [trustedNetworkOf] adds the second half.
 */
internal fun passesSenderRule(info: BridgeInfo, ownServerName: String?): Boolean {
    if (ownServerName.isNullOrEmpty()) return false
    if (info.sender != info.bridgeBot) return false
    if (info.bridgeBot.domainName != ownServerName) return false
    return info.protocolId.isNotEmpty()
}

/**
 * The whole trust rule, checked against the registry's networks as they are now, every time the badges are computed
 * (so a registry that loads or refreshes later still counts, and a cached answer is checked again). An event labels a
 * room only when it passes [passesSenderRule] and its `bridgebot` is the bot of a network in [networks] (a bridge
 * the user's homeserver lists and that answered with the user's token), and its `protocol.id` is that network's
 * `network_id` or bridge type. Returns that network, or null: a bot the registry does not know labels nothing.
 */
internal fun trustedNetworkOf(info: BridgeInfo, ownServerName: String?, networks: List<Network>): Network? {
    if (!passesSenderRule(info, ownServerName)) return null
    return networks.firstOrNull { network ->
        network.botUserId == info.bridgeBot && (info.protocolId == network.networkId || info.protocolId == network.bridgeType)
    }
}

/** The first of a room's [candidates] (in the order [chooseBridgeInfo] gave) that labels it, with its network. */
internal fun labelOf(candidates: List<BridgeInfo>, ownServerName: String?, networks: List<Network>): Pair<BridgeInfo, Network>? {
    for (info in candidates) {
        val network = trustedNetworkOf(info, ownServerName, networks) ?: continue
        return info to network
    }
    return null
}

/** What [chooseBridgeInfo] found in a room's state. */
internal data class BridgeInfoChoice(
    /**
     * The events that passed [passesSenderRule], best first: [BRIDGE_INFO_TYPE] before [LEGACY_BRIDGE_INFO_TYPE], then
     * by state key, one per bot and type, the same content kept once, at most [MAX_BRIDGE_INFO_CANDIDATES]. Empty when
     * none passed.
     */
    val candidates: List<BridgeInfo>,
    /** Events that failed the trust rule. Counted for the log, never logged themselves. */
    val untrusted: Int,
    /** True when several state keys held a trusted event (more than one bridge claims the room). */
    val severalTrusted: Boolean,
)

/**
 * Keeps the events of a room that pass [passesSenderRule], in order of preference. Which one labels the room is
 * decided later by [labelOf], against the registry as it is then: an event whose bot the registry does not know is
 * skipped there, so it can neither take a known network's badge nor hide a known bot's legacy event.
 */
internal fun chooseBridgeInfo(events: List<BridgeInfoEvent>, ownServerName: String?): BridgeInfoChoice {
    val trusted = events.filter { passesSenderRule(it.info, ownServerName) }
    // One event per bot and type, so that a user who names themself as the bot in many state keys cannot push the real
    // bot's event out of the cap (second M7 audit).
    val ordered = (
        trusted.filter { it.type == BRIDGE_INFO_TYPE }.sortedBy { it.stateKey } +
            trusted.filter { it.type == LEGACY_BRIDGE_INFO_TYPE }.sortedBy { it.stateKey }
        ).distinctBy { it.info.bridgeBot to it.type }
    return BridgeInfoChoice(
        candidates = ordered.map { it.info }.distinct().take(MAX_BRIDGE_INFO_CANDIDATES),
        untrusted = events.size - trusted.size,
        severalTrusted = trusted.map { it.stateKey }.distinct().size > 1,
    )
}

/**
 * Cuts a bridge's text to [MAX_BRIDGE_TEXT_LENGTH] characters (code points), with control, format (which includes the
 * bidirectional controls such as U+202E) and unpaired surrogate characters removed, and spaces trimmed at both ends.
 * Spaces include the no-break ones (U+00A0, U+2007, U+202F), so a text of only spaces is empty.
 */
internal fun cleanBridgeText(text: String): String {
    val out = StringBuilder()
    var count = 0
    var i = 0
    while (i < text.length && count < MAX_BRIDGE_TEXT_LENGTH) {
        val codePoint = text.codePointAt(i)
        i += Character.charCount(codePoint)
        when (Character.getType(codePoint)) {
            Character.CONTROL.toInt(), Character.FORMAT.toInt(), Character.SURROGATE.toInt(),
            Character.UNASSIGNED.toInt(), Character.PRIVATE_USE.toInt(),
            Character.LINE_SEPARATOR.toInt(), Character.PARAGRAPH_SEPARATOR.toInt() -> continue
        }
        if (count == 0 && isSpace(codePoint)) continue
        out.appendCodePoint(codePoint)
        count++
    }
    return out.toString().trimEnd { isSpace(it.code) }
}

private fun isSpace(codePoint: Int): Boolean = Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint)

/** An `mxc://` URL of at most [MAX_ICON_URL_LENGTH] characters with no whitespace or control characters, else null. */
internal fun cleanIconUrl(url: String): String? {
    if (!url.startsWith("mxc://") || url.length > MAX_ICON_URL_LENGTH) return null
    if (url.length <= "mxc://".length) return null
    // By code point, so a format character outside the basic plane (U+E0001) is seen too.
    var i = 0
    while (i < url.length) {
        val codePoint = url.codePointAt(i)
        i += Character.charCount(codePoint)
        if (isSpace(codePoint) || Character.isISOControl(codePoint)) return null
        when (Character.getType(codePoint)) {
            Character.FORMAT.toInt(), Character.SURROGATE.toInt(), Character.UNASSIGNED.toInt(), Character.PRIVATE_USE.toInt() -> return null
        }
    }
    return url
}

private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
