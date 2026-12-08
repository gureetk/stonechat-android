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
 * [poll] reads one `/sync` and turns it into memberships and space filters.
 *
 * M7: the filters follow the SDK's two levels (`matrix-sdk-ui` `spaces/mod.rs`, as the M7 brief describes them). Edges
 * come from the joined spaces' `m.space.child` events and from joined rooms' `m.space.parent` claims, both only between
 * joined rooms. A level 0 filter is a joined space with no joined parent, listing its direct children. Each child of
 * it that is a joined space gets a level 1 filter listing all its descendants. Creators come from `m.room.create`
 * (sender and `additional_creators`), for joined rooms and, through the stripped state, for invites.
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
    private var creators: Map<RoomId, Set<UserId>> = emptyMap()
    private var spaces: Map<RoomId, Boolean> = emptyMap()

    /** The inviters seen in the last [poll], for the report. */
    val lastInviters: Map<RoomId, UserId> get() = inviters
    val joinCalls = mutableListOf<RoomId>()

    suspend fun poll() {
        val sync = get("/_matrix/client/v3/sync?timeout=0&full_state=true")
        val rooms = sync["rooms"]?.jsonObject ?: JsonObject(emptyMap())
        val result = HashMap<RoomId, RoomMembership>()
        val invitedBy = HashMap<RoomId, UserId>()
        val creatorsOf = HashMap<RoomId, Set<UserId>>()
        val isSpace = HashMap<RoomId, Boolean>()
        rooms["invite"]?.jsonObject?.forEach { (id, room) ->
            val roomId = RoomId(id)
            result[roomId] = RoomMembership.INVITED
            val events = room.jsonObject["invite_state"]?.jsonObject?.get("events")?.jsonArray?.map { it.jsonObject }.orEmpty()
            // The invite's own member event (membership "invite") is sent by the inviter.
            events.firstOrNull { it.string("type") == "m.room.member" && it["content"]?.jsonObject?.string("membership") == "invite" }
                ?.string("sender")
                ?.let { invitedBy[roomId] = UserId(it) }
            events.firstOrNull { it.string("type") == "m.room.create" }?.let { create ->
                creatorsOf[roomId] = create.creators()
                isSpace[roomId] = create["content"]?.jsonObject?.string("type") == "m.space"
            }
        }
        rooms["leave"]?.jsonObject?.keys?.forEach { result[RoomId(it)] = RoomMembership.LEFT }
        val childEdges = HashMap<RoomId, MutableSet<RoomId>>()
        val parentClaims = HashMap<RoomId, MutableSet<RoomId>>()
        rooms["join"]?.jsonObject?.forEach { (id, room) ->
            val roomId = RoomId(id)
            result[roomId] = RoomMembership.JOINED
            val events = buildList {
                room.jsonObject["state"]?.jsonObject?.get("events")?.jsonArray?.let { addAll(it) }
                room.jsonObject["timeline"]?.jsonObject?.get("events")?.jsonArray?.let { addAll(it) }
            }.map { it.jsonObject }.filter { "state_key" in it }
            val create = events.firstOrNull { it.string("type") == "m.room.create" }
            isSpace[roomId] = create?.get("content")?.jsonObject?.string("type") == "m.space"
            create?.let { creatorsOf[roomId] = it.creators() }
            // A state event with an empty content (no "via") removes the link.
            events.filter { it.string("type") == "m.space.child" && it["content"]?.jsonObject?.get("via") is JsonArray }
                .mapNotNull { it.string("state_key") }
                .forEach { childEdges.getOrPut(roomId) { mutableSetOf() } += RoomId(it) }
            events.filter { it.string("type") == "m.space.parent" && it["content"]?.jsonObject?.get("via") is JsonArray }
                .mapNotNull { it.string("state_key") }
                .forEach { parentClaims.getOrPut(roomId) { mutableSetOf() } += RoomId(it) }
        }
        memberships = result
        inviters = invitedBy
        creators = creatorsOf
        spaces = isSpace
        filters.value = buildFilters(result, isSpace, childEdges, parentClaims)
    }

    private fun buildFilters(
        memberships: Map<RoomId, RoomMembership>,
        isSpace: Map<RoomId, Boolean>,
        childEdges: Map<RoomId, Set<RoomId>>,
        parentClaims: Map<RoomId, Set<RoomId>>,
    ): List<SpaceRooms> {
        val joined = memberships.filterValues { it == RoomMembership.JOINED }.keys
        val joinedSpaces = joined.filter { isSpace[it] == true }.toSet()
        // Edges parent -> child between rooms the user has joined: the space's child events, and the child's parent claims.
        // The SDK takes parent claims from joined spaces only; this model takes them from any joined room, which is
        // looser, the safe side for a test of what the registry refuses.
        val children = HashMap<RoomId, MutableSet<RoomId>>()
        for ((space, kids) in childEdges) if (space in joinedSpaces) kids.forEach { children.getOrPut(space) { linkedSetOf() } += it }
        for ((room, parents) in parentClaims) parents.filter { it in joinedSpaces }.forEach { children.getOrPut(it) { linkedSetOf() } += room }
        val hasJoinedParent = children.values.flatten().toSet()
        val result = mutableListOf<SpaceRooms>()
        for (top in joinedSpaces.filter { it !in hasJoinedParent }.sortedBy { it.value }) {
            val direct = children[top].orEmpty().toList()
            result += SpaceRooms(top, direct)
            for (child in direct.filter { it in joinedSpaces }) {
                val all = linkedSetOf<RoomId>()
                val queue = ArrayDeque(children[child].orEmpty())
                while (queue.isNotEmpty()) {
                    val next = queue.removeFirst()
                    if (next == child || !all.add(next)) continue
                    children[next]?.let { queue.addAll(it) }
                }
                result += SpaceRooms(child, all.toList())
            }
        }
        return result
    }

    override suspend fun creators(roomId: RoomId): Set<UserId>? = creators[roomId]?.takeIf { it.isNotEmpty() }

    override suspend fun isSpace(roomId: RoomId): Boolean? = spaces[roomId]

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

/** The sender of an `m.room.create` event and its `additional_creators` (room version 12). */
private fun JsonObject.creators(): Set<UserId> {
    val additional = (get("content") as? JsonObject)?.get("additional_creators") as? JsonArray
    return (listOfNotNull(string("sender")) + additional.orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content })
        .map { UserId(it) }
        .toSet()
}
