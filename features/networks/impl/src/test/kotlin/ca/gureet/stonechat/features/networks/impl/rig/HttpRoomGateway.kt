/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.rig

import ca.gureet.stonechat.features.networks.impl.http.awaitAnswer
import ca.gureet.stonechat.features.networks.impl.registry.BridgeRoomGateway
import ca.gureet.stonechat.features.networks.impl.registry.JoinOutcome
import ca.gureet.stonechat.features.networks.impl.registry.RoomMembership
import ca.gureet.stonechat.features.networks.impl.registry.SpaceRooms
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * [BridgeRoomGateway] over the Matrix client-server API, for the rig test. Stands in for the SDK:
 * [poll] reads one `/sync` and turns it into memberships and space filters (each joined space with its
 * `m.space.child` rooms, like the SDK's level-0 filters).
 */
internal class HttpRoomGateway(
    private val homeserver: String,
    private val token: String,
    private val http: OkHttpClient = OkHttpClient(),
) : BridgeRoomGateway {
    private val filters = MutableStateFlow<List<SpaceRooms>>(emptyList())
    override val spaceFilters: StateFlow<List<SpaceRooms>> = filters

    private var memberships: Map<RoomId, RoomMembership> = emptyMap()
    private var inviters: Map<RoomId, UserId> = emptyMap()

    /** The inviters seen in the last [poll], for the report. */
    val lastInviters: Map<RoomId, UserId> get() = inviters
    val joinCalls = mutableListOf<RoomId>()

    suspend fun poll() {
        val sync = get("/_matrix/client/v3/sync?timeout=0&full_state=true")
        val rooms = sync["rooms"]?.jsonObject ?: JsonObject(emptyMap())
        val result = HashMap<RoomId, RoomMembership>()
        val spaces = mutableListOf<SpaceRooms>()
        val invitedBy = HashMap<RoomId, UserId>()
        rooms["invite"]?.jsonObject?.forEach { (id, room) ->
            result[RoomId(id)] = RoomMembership.INVITED
            // The invite's own member event (membership "invite") is sent by the inviter.
            room.jsonObject["invite_state"]?.jsonObject?.get("events")?.jsonArray
                ?.map { it.jsonObject }
                ?.firstOrNull { it.string("type") == "m.room.member" && it["content"]?.jsonObject?.string("membership") == "invite" }
                ?.string("sender")
                ?.let { invitedBy[RoomId(id)] = UserId(it) }
        }
        rooms["leave"]?.jsonObject?.keys?.forEach { result[RoomId(it)] = RoomMembership.LEFT }
        rooms["join"]?.jsonObject?.forEach { (id, room) ->
            result[RoomId(id)] = RoomMembership.JOINED
            val events = buildList {
                room.jsonObject["state"]?.jsonObject?.get("events")?.jsonArray?.let { addAll(it) }
                room.jsonObject["timeline"]?.jsonObject?.get("events")?.jsonArray?.let { addAll(it) }
            }.map { it.jsonObject }.filter { "state_key" in it }
            val isSpace = events.any { it.string("type") == "m.room.create" && it["content"]?.jsonObject?.string("type") == "m.space" }
            if (isSpace) {
                val children = events
                    .filter { it.string("type") == "m.space.child" && it["content"]?.jsonObject?.get("via") is JsonArray }
                    .mapNotNull { it.string("state_key") }
                    .distinct()
                    .map { RoomId(it) }
                spaces += SpaceRooms(RoomId(id), children)
            }
        }
        memberships = result
        inviters = invitedBy
        filters.value = spaces
    }

    override suspend fun membership(roomId: RoomId): RoomMembership? = memberships[roomId]

    override suspend fun inviter(roomId: RoomId): UserId? = inviters[roomId]

    override suspend fun joinedRoomIds(): Set<RoomId> =
        get("/_matrix/client/v3/joined_rooms")["joined_rooms"]!!.jsonArray.map { RoomId(it.jsonPrimitive.content) }.toSet()

    override suspend fun join(roomId: RoomId): JoinOutcome {
        joinCalls += roomId
        val url = "$homeserver/_matrix/client/v3/join/".toHttpUrl().newBuilder().addPathSegment(roomId.value).build()
        val request = Request.Builder().url(url).header("Authorization", "Bearer $token")
            .post("{}".toRequestBody("application/json".toMediaType())).build()
        val answer = http.newCall(request).awaitAnswer()
        return when {
            answer.code in 200..299 -> JoinOutcome.Joined
            answer.code == 429 -> JoinOutcome.RateLimited(
                runCatching { Json.parseToJsonElement(answer.body).jsonObject["retry_after_ms"]?.jsonPrimitive?.longOrNull }.getOrNull()
            )
            else -> JoinOutcome.Failed
        }
    }

    private suspend fun get(path: String): JsonObject {
        val request = Request.Builder().url("$homeserver$path").header("Authorization", "Bearer $token").build()
        // A sync answer can be large; this is test code talking to the local rig only.
        val answer = http.newCall(request).awaitAnswer(maxBytes = 64L * 1024 * 1024)
        check(answer.code in 200..299) { "GET ${path.substringBefore('?')}: HTTP ${answer.code}" }
        return Json.parseToJsonElement(answer.body).jsonObject
    }
}

private fun JsonObject.string(key: String): String? = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
