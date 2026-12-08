/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.origin

import ca.gureet.stonechat.features.networks.impl.client.toUserIdOrNull
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The two event types mautrix bridges put their bridge info in. bridgev2 sends both with the same content. */
internal const val BRIDGE_INFO_TYPE = "m.bridge"
internal const val LEGACY_BRIDGE_INFO_TYPE = "uk.half-shot.bridge"

internal const val MAX_BRIDGE_TEXT_LENGTH = 32
internal const val MAX_ICON_URL_LENGTH = 512

/**
 * What a room's bridge info event says, after [parseBridgeInfoEvent] cleaned it. Shapes read in mautrix-go
 * `bridgev2/portal.go` (`getBridgeInfo`): `protocol` is the network, `network` is the chat's parent portal (a WhatsApp
 * community, a Discord category), present only when the chat has a parent.
 */
internal data class BridgeInfo(
    /** `protocol.id`: the network's ID, the key of a network (the same value as `whoami`'s `network_id`). */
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
    /** True when [bridgeBot] is the bot of a bridge the registry knows (one that answered with the user's token). */
    val verified: Boolean = false,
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
 * The trust rule (M7 brief, decision 5). Anyone with the power to send state in a room can write a bridge info event
 * that names any bot, so an event is believed only when:
 * (a) its sender is the bot it names (`content.bridgebot`): only that bot, or the homeserver admin, can send as it,
 * (b) that bot is on the user's own server [ownServerName]: the user's server only runs its own bridges' bots,
 * (c) `protocol.id` is not empty (already enforced by [parseBridgeInfoEvent]).
 */
internal fun isTrustedBridgeInfo(info: BridgeInfo, ownServerName: String?): Boolean {
    if (ownServerName.isNullOrEmpty()) return false
    if (info.sender != info.bridgeBot) return false
    if (info.bridgeBot.domainName != ownServerName) return false
    return info.protocolId.isNotEmpty()
}

/** What [chooseBridgeInfo] found in a room's state. */
internal data class BridgeInfoChoice(
    /** The event to believe, or null when no event passed the trust rule. */
    val info: BridgeInfo?,
    /** Events that failed the trust rule. Counted for the log, never logged themselves. */
    val untrusted: Int,
    /** True when several state keys held a trusted event (more than one bridge claims the room). */
    val severalTrusted: Boolean,
)

/**
 * Picks one bridge info from a room's bridge info events. [BRIDGE_INFO_TYPE] wins over [LEGACY_BRIDGE_INFO_TYPE] (the
 * legacy type is read only when the room has no trusted event of the new type). Among several trusted events of one
 * type, the one whose bot is in [knownBots] wins, else the first by state key. The result is marked verified when its
 * bot is in [knownBots].
 */
internal fun chooseBridgeInfo(events: List<BridgeInfoEvent>, ownServerName: String?, knownBots: Set<UserId>): BridgeInfoChoice {
    val trusted = events.filter { isTrustedBridgeInfo(it.info, ownServerName) }
    val untrusted = events.size - trusted.size
    val ofType = trusted.filter { it.type == BRIDGE_INFO_TYPE }.ifEmpty { trusted.filter { it.type == LEGACY_BRIDGE_INFO_TYPE } }
    if (ofType.isEmpty()) return BridgeInfoChoice(info = null, untrusted = untrusted, severalTrusted = false)
    val sorted = ofType.sortedBy { it.stateKey }
    val chosen = sorted.firstOrNull { it.info.bridgeBot in knownBots } ?: sorted.first()
    return BridgeInfoChoice(
        info = chosen.info.copy(verified = chosen.info.bridgeBot in knownBots),
        untrusted = untrusted,
        severalTrusted = sorted.map { it.stateKey }.distinct().size > 1,
    )
}

/**
 * Cuts a bridge's text to [MAX_BRIDGE_TEXT_LENGTH] characters (code points), with control, format (which includes the
 * bidirectional controls such as U+202E) and unpaired surrogate characters removed, and spaces trimmed at both ends.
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
        if (count == 0 && Character.isWhitespace(codePoint)) continue
        out.appendCodePoint(codePoint)
        count++
    }
    return out.toString().trimEnd()
}

/** An `mxc://` URL of at most [MAX_ICON_URL_LENGTH] characters with no whitespace or control characters, else null. */
internal fun cleanIconUrl(url: String): String? {
    if (!url.startsWith("mxc://") || url.length > MAX_ICON_URL_LENGTH) return null
    if (url.length <= "mxc://".length) return null
    if (url.any { it.isWhitespace() || it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }) return null
    return url
}

private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
