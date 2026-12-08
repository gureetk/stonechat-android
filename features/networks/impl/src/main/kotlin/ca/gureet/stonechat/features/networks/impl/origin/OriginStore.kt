/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.origin

import ca.gureet.stonechat.features.networks.impl.client.toRoomIdOrNull
import ca.gureet.stonechat.features.networks.impl.client.toUserIdOrNull
import ca.gureet.stonechat.features.networks.impl.persist.SmallJsonFile
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days

internal const val ORIGINS_FILE_NAME = "stonechat-origins.json"
internal const val ORIGINS_FILE_VERSION = 1
internal const val ORIGINS_MAX_FILE_BYTES = 1024L * 1024L
internal const val ORIGINS_MAX_ROOMS = 5_000

/** How long a result is kept before the room is asked again. */
internal val FOUND_TTL: Duration = 90.days
internal val NONE_TTL: Duration = 30.days
internal val NOT_READABLE_TTL: Duration = 1.days

/** The bridge info check of one room. */
internal data class OriginCheck(
    /** The trusted bridge info, or null when the room has none ("none"). */
    val info: BridgeInfo?,
    val checkedAtMs: Long,
    val expiresAtMs: Long,
)

/**
 * The detected origins of rooms, from their bridge info (M7 brief, Part 2). A cache: the file is in the session's cache
 * directory, so Clear cache rebuilds it. At most [maxRooms] rooms and [ORIGINS_MAX_FILE_BYTES] on disk; when full, the
 * oldest check is dropped first. Loaded once, on first use.
 */
internal class OriginStore(
    private val file: SmallJsonFile<OriginsFileDto>?,
    private val maxRooms: Int = ORIGINS_MAX_ROOMS,
    private val maxFileBytes: Long = ORIGINS_MAX_FILE_BYTES - 16L * 1024L,
) {
    private val mutex = Mutex()
    private var loaded = false
    private val checks = LinkedHashMap<RoomId, OriginCheck>()
    private val found = MutableStateFlow<Map<RoomId, BridgeInfo>>(emptyMap())

    /** Every room whose bridge info was found and trusted, expired or not (an old answer is still the best known). */
    val foundInfo: StateFlow<Map<RoomId, BridgeInfo>> = found.asStateFlow()

    suspend fun load() = locked { }

    /** The check of [roomId], or null when it was never checked or the check was forgotten. */
    suspend fun check(roomId: RoomId): OriginCheck? = locked { checks[roomId] }

    /** True when [roomId] was checked and the check has not expired at [nowMs]. */
    suspend fun isFresh(roomId: RoomId, nowMs: Long): Boolean = locked { checks[roomId]?.let { nowMs < it.expiresAtMs } == true }

    suspend fun put(roomId: RoomId, check: OriginCheck) {
        locked {
            checks.remove(roomId)
            checks[roomId] = check
            trim()
            publish()
        }
        save()
    }

    suspend fun forget(roomId: RoomId) {
        val removed = locked { (checks.remove(roomId) != null).also { if (it) publish() } }
        if (removed) save()
    }

    private suspend fun <T> locked(block: () -> T): T = mutex.withLock {
        if (!loaded) {
            loaded = true
            file?.read()?.takeIf { it.version == ORIGINS_FILE_VERSION }?.rooms
                ?.mapNotNull { dto -> dto.toEntry() }
                ?.sortedBy { it.second.checkedAtMs }
                ?.forEach { (roomId, check) -> checks[roomId] = check }
            trim()
            publish()
        }
        block()
    }

    /**
     * Call with [mutex] held. The map is in order of insertion, which is the order of the checks, so the oldest go first.
     * Keeps at most [maxRooms] rooms, and few enough that the file stays under [maxFileBytes] (a file over the cap would
     * read as empty), counted at four bytes a character.
     */
    private fun trim() {
        var bytes = checks.entries.sumOf { (roomId, check) -> estimatedBytes(roomId, check) }
        val iterator = checks.entries.iterator()
        var extra = checks.size - maxRooms
        while ((extra > 0 || bytes > maxFileBytes) && iterator.hasNext()) {
            val (roomId, check) = iterator.next()
            bytes -= estimatedBytes(roomId, check)
            iterator.remove()
            extra--
        }
    }

    private fun publish() {
        found.value = checks.entries.mapNotNull { (roomId, check) -> check.info?.let { roomId to it } }.toMap()
    }

    private suspend fun save() {
        val file = file ?: return
        file.write { locked { OriginsFileDto(ORIGINS_FILE_VERSION, checks.map { (roomId, check) -> check.toDto(roomId) }) } }
    }
}

/** An upper bound of one entry's size in the file: its strings in UTF-8, plus the keys, numbers and punctuation. */
private fun estimatedBytes(roomId: RoomId, check: OriginCheck): Long {
    val info = check.info
    val strings = listOfNotNull(
        roomId.value,
        info?.protocolId,
        info?.protocolName,
        info?.protocolIconMxc,
        info?.groupId,
        info?.groupName,
        info?.bridgeBot?.value,
        info?.sender?.value,
    )
    return strings.sumOf { utf8Bytes(it) } + 200L
}

/** At most 3 bytes for a char: a surrogate pair (two chars) is 4 bytes in UTF-8, so this never counts too few. */
private fun utf8Bytes(text: String): Long = text.sumOf { c -> if (c.code < 0x80) 1L else if (c.code < 0x800) 2L else 3L }

@Serializable
internal data class OriginsFileDto(
    val version: Int = 0,
    val rooms: List<OriginCheckDto> = emptyList(),
)

@Serializable
internal data class OriginCheckDto(
    @SerialName("room") val roomId: String,
    @SerialName("checked") val checkedAtMs: Long,
    @SerialName("expires") val expiresAtMs: Long,
    /** Absent for "none". */
    @SerialName("found") val found: BridgeInfoDto? = null,
)

@Serializable
internal data class BridgeInfoDto(
    @SerialName("protocol") val protocolId: String,
    @SerialName("name") val protocolName: String? = null,
    @SerialName("icon") val protocolIconMxc: String? = null,
    @SerialName("group") val groupId: String? = null,
    @SerialName("group_name") val groupName: String? = null,
    @SerialName("bot") val bridgeBot: String,
    @SerialName("sender") val sender: String,
    @SerialName("verified") val verified: Boolean = false,
)

private fun OriginCheck.toDto(roomId: RoomId) = OriginCheckDto(
    roomId = roomId.value,
    checkedAtMs = checkedAtMs,
    expiresAtMs = expiresAtMs,
    found = info?.let {
        BridgeInfoDto(
            protocolId = it.protocolId,
            protocolName = it.protocolName,
            protocolIconMxc = it.protocolIconMxc,
            groupId = it.groupId,
            groupName = it.groupName,
            bridgeBot = it.bridgeBot.value,
            sender = it.sender.value,
            verified = it.verified,
        )
    },
)

/** A file entry back to a check, cleaned again as if it came from a room: the cache file is not trusted more than the room. */
private fun OriginCheckDto.toEntry(): Pair<RoomId, OriginCheck>? {
    val room = roomId.toRoomIdOrNull() ?: return null
    val info = found?.let { dto ->
        val protocolId = cleanBridgeText(dto.protocolId).takeIf { it.isNotEmpty() } ?: return null
        BridgeInfo(
            protocolId = protocolId,
            protocolName = dto.protocolName?.let(::cleanBridgeText)?.takeIf { it.isNotEmpty() },
            protocolIconMxc = dto.protocolIconMxc?.let(::cleanIconUrl),
            groupId = dto.groupId?.let(::cleanBridgeText)?.takeIf { it.isNotEmpty() },
            groupName = dto.groupName?.let(::cleanBridgeText)?.takeIf { it.isNotEmpty() },
            bridgeBot = dto.bridgeBot.toUserIdOrNull() ?: return null,
            sender = dto.sender.toUserIdOrNull() ?: return null,
            verified = dto.verified,
        )
    }
    return room to OriginCheck(info = info, checkedAtMs = checkedAtMs, expiresAtMs = expiresAtMs)
}
