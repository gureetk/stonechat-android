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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days

internal const val ORIGINS_FILE_NAME = "stonechat-origins.json"
/** Version 2 (M7 audit fixes) keeps every trusted candidate of a room; a version 1 file is dropped and rebuilt. */
internal const val ORIGINS_FILE_VERSION = 2
internal const val ORIGINS_MAX_FILE_BYTES = 1024L * 1024L
internal const val ORIGINS_MAX_ROOMS = 5_000

/** Time between a change and its save: a scroll past many new rooms writes the file once, not once per room. */
internal const val ORIGINS_SAVE_DELAY_MS = 2_000L

/** How long a result is kept before the room is asked again. */
internal val FOUND_TTL: Duration = 90.days
internal val NONE_TTL: Duration = 30.days
internal val NOT_READABLE_TTL: Duration = 1.days

/** The bridge info check of one room. */
internal data class OriginCheck(
    /**
     * The room's bridge info events that passed the first half of the trust rule, best first (see [chooseBridgeInfo]);
     * empty when the room has none ("none"). Which one labels the room is decided against the registry each time
     * ([labelOf]), so nothing about the registry is frozen in the cache.
     */
    val candidates: List<BridgeInfo>,
    val checkedAtMs: Long,
    val expiresAtMs: Long,
)

/**
 * The detected origins of rooms, from their bridge info (M7 brief, Part 2). A cache: the file is in the session's cache
 * directory, so Clear cache rebuilds it. At most [maxRooms] rooms and [ORIGINS_MAX_FILE_BYTES] on disk; when full, the
 * oldest check is dropped first. Loaded once, on first use.
 *
 * With a [saveScope], a change is saved [saveDelayMs] later, together with every change made in the meantime; checks
 * made in the last moments before the session ends may be lost, which only means asking about those rooms again.
 * Without one (tests), every change is saved at once.
 */
internal class OriginStore(
    private val file: SmallJsonFile<OriginsFileDto>?,
    private val maxRooms: Int = ORIGINS_MAX_ROOMS,
    private val maxFileBytes: Long = ORIGINS_MAX_FILE_BYTES - 16L * 1024L,
    private val saveScope: CoroutineScope? = null,
    private val saveContext: CoroutineContext = EmptyCoroutineContext,
    private val saveDelayMs: Long = ORIGINS_SAVE_DELAY_MS,
) {
    private val mutex = Mutex()
    private var loaded = false
    private val checks = LinkedHashMap<RoomId, OriginCheck>()
    private val found = MutableStateFlow<Map<RoomId, List<BridgeInfo>>>(emptyMap())
    private val saveScheduled = AtomicBoolean(false)

    /**
     * The trusted candidates of every room that has any, expired or not (an old answer is still the best known one).
     * Not yet checked against the registry: see [labelOf].
     */
    val foundInfo: StateFlow<Map<RoomId, List<BridgeInfo>>> = found.asStateFlow()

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
        requestSave()
    }

    suspend fun forget(roomId: RoomId) {
        val removed = locked { (checks.remove(roomId) != null).also { if (it) publish() } }
        if (removed) requestSave()
    }

    private suspend fun <T> locked(block: () -> T): T = mutex.withLock {
        if (!loaded) {
            loaded = true
            file?.read()?.takeIf { it.version == ORIGINS_FILE_VERSION }?.rooms
                ?.takeLast(maxRooms)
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
        found.value = checks.entries.mapNotNull { (roomId, check) -> check.candidates.takeIf { it.isNotEmpty() }?.let { roomId to it } }.toMap()
    }

    /** Saves now without a [saveScope]; otherwise once, [saveDelayMs] after the first change not saved yet. */
    private suspend fun requestSave() {
        val scope = saveScope ?: return save()
        if (!saveScheduled.compareAndSet(false, true)) return
        scope.launch(saveContext) {
            delay(saveDelayMs)
            // Cleared before the write, which takes the state when it runs: a change made during the write is saved again.
            saveScheduled.set(false)
            save()
        }
    }

    private suspend fun save() {
        val file = file ?: return
        file.write { locked { OriginsFileDto(ORIGINS_FILE_VERSION, checks.map { (roomId, check) -> check.toDto(roomId) }) } }
    }
}

/** An upper bound of one entry's size in the file: its strings in UTF-8, plus the keys, numbers and punctuation. */
private fun estimatedBytes(roomId: RoomId, check: OriginCheck): Long {
    val strings = listOf(roomId.value) + check.candidates.flatMap { info ->
        listOfNotNull(info.protocolId, info.protocolName, info.protocolIconMxc, info.groupId, info.groupName, info.bridgeBot.value, info.sender.value)
    }
    return strings.sumOf { utf8Bytes(it) } + 100L + 150L * check.candidates.size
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
    /** Empty for "none". */
    @SerialName("found") val found: List<BridgeInfoDto> = emptyList(),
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
)

private fun OriginCheck.toDto(roomId: RoomId) = OriginCheckDto(
    roomId = roomId.value,
    checkedAtMs = checkedAtMs,
    expiresAtMs = expiresAtMs,
    found = candidates.map {
        BridgeInfoDto(
            protocolId = it.protocolId,
            protocolName = it.protocolName,
            protocolIconMxc = it.protocolIconMxc,
            groupId = it.groupId,
            groupName = it.groupName,
            bridgeBot = it.bridgeBot.value,
            sender = it.sender.value,
        )
    },
)

/**
 * A file entry back to a check, cleaned again as if it came from a room: the cache file is not trusted more than the
 * room. A candidate that does not read back is dropped. The trust rule itself is checked again whenever the badges are
 * computed ([labelOf]).
 */
private fun OriginCheckDto.toEntry(): Pair<RoomId, OriginCheck>? {
    val room = roomId.toRoomIdOrNull() ?: return null
    val candidates = found.take(MAX_BRIDGE_INFO_CANDIDATES).mapNotNull { dto ->
        val protocolId = cleanBridgeText(dto.protocolId).takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        BridgeInfo(
            protocolId = protocolId,
            protocolName = dto.protocolName?.let(::cleanBridgeText)?.takeIf { it.isNotEmpty() },
            protocolIconMxc = dto.protocolIconMxc?.let(::cleanIconUrl),
            groupId = dto.groupId?.let(::cleanBridgeText)?.takeIf { it.isNotEmpty() },
            groupName = dto.groupName?.let(::cleanBridgeText)?.takeIf { it.isNotEmpty() },
            bridgeBot = dto.bridgeBot.toUserIdOrNull() ?: return@mapNotNull null,
            sender = dto.sender.toUserIdOrNull() ?: return@mapNotNull null,
        )
    }
    // An entry whose candidates all failed to read back is not kept as a "none": the room is asked again.
    if (found.isNotEmpty() && candidates.isEmpty()) return null
    return room to OriginCheck(candidates = candidates, checkedAtMs = checkedAtMs, expiresAtMs = expiresAtMs)
}
