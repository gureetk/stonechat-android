/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.origin

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/**
 * Bridge info events shaped like mautrix-go bridgev2's `getBridgeInfo` (read at `fd4e4c8`): `bridgebot`, `creator`,
 * `protocol`, `channel`, `network` only for a chat with a parent, `com.beeper.room_type.v2`. Hand-made test data.
 */
internal object BridgeInfoFixtures {
    const val BOT = "@whatsappbot:example.org"
    const val OWN_SERVER = "example.org"

    fun event(
        type: String = BRIDGE_INFO_TYPE,
        stateKey: String = "example.org/whatsapp",
        sender: String = BOT,
        bridgeBot: String = BOT,
        protocolId: String = "whatsapp",
        protocolName: String = "WhatsApp",
        protocolIcon: String? = "mxc://example.org/whatsapp-icon",
        network: String? = null,
    ): JsonObject {
        val icon = protocolIcon?.let { ""","avatar_url":"$it"""" }.orEmpty()
        val networkPart = network?.let { ""","network":{"id":"$it","displayname":"Name of $it"}""" }.orEmpty()
        return Json.parseToJsonElement(
            """
            {"type":"$type","state_key":"$stateKey","sender":"$sender","event_id":"${'$'}event","origin_server_ts":1,
             "content":{"bridgebot":"$bridgeBot","creator":"$bridgeBot",
               "protocol":{"id":"$protocolId","displayname":"$protocolName"$icon,"external_url":"https://example.org"},
               "channel":{"id":"chat-1","displayname":"A chat"}$networkPart,
               "com.beeper.room_type.v2":"group"}}
            """.trimIndent()
        ).jsonObject
    }
}
