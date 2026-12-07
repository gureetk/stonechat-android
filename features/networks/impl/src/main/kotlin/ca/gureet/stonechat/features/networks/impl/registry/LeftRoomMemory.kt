/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.registry

import ca.gureet.stonechat.features.networks.impl.client.toRoomIdOrNull
import ca.gureet.stonechat.features.networks.impl.persist.SmallJsonFile
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import timber.log.Timber

private const val TAG = "StonechatBridges"
internal const val LEFT_ROOMS_FILE_VERSION = 1
internal const val LEFT_ROOMS_FILE_NAME = "stonechat-left-rooms.json"

/**
 * The size the left-rooms file may reach: both sets full of the longest room IDs Matrix allows (255 bytes), with
 * quotes and commas. Typical IDs are about 40 bytes, so a real file stays far below this.
 */
internal const val LEFT_ROOMS_MAX_FILE_BYTES = (10_000L + 20_000L) * (255L + 3L) + 1_024L

/**
 * Remembers bridged rooms the registry must never join or accept by itself again (owner decision, 2026-12-07:
 * a chat the user leaves stays left).
 *
 * Two sets, both kept in the session's files directory so that Clear cache cannot undo a leave:
 * - **left**: rooms the user left or declined, through this app or seen as left or banned by a refresh.
 * - **joined**: bridge rooms a refresh has seen the user joined to. An invite to one of these later means the user
 *   left it somewhere else and the bridge invited them again, so it moves to **left**.
 *
 * Only room IDs are stored. Each set is capped; the oldest entries are dropped first. A file that cannot be read
 * starts both sets empty and never stops the app.
 */
internal class LeftRoomMemory(
    private val file: SmallJsonFile<LeftRoomsFileDto>?,
    private val maxLeft: Int = 10_000,
    private val maxJoined: Int = 20_000,
) {
    private val mutex = Mutex()
    private var loaded = false
    private val left = LinkedHashSet<RoomId>()
    private val joined = LinkedHashSet<RoomId>()

    /** True when the registry must not join or accept [roomId] by itself. */
    suspend fun isLeft(roomId: RoomId): Boolean = locked { roomId in left }

    suspend fun wasJoined(roomId: RoomId): Boolean = locked { roomId in joined }

    suspend fun leftRoomIds(): Set<RoomId> = locked { left.toSet() }

    suspend fun rememberLeft(roomIds: Collection<RoomId>) {
        val added = locked {
            val count = roomIds.count { left.add(it) }
            joined.removeAll(roomIds.toSet())
            trim(left, maxLeft)
            count
        }
        if (added > 0) {
            Timber.tag(TAG).d("remembered $added left bridge rooms")
            save()
        }
    }

    suspend fun rememberJoined(roomIds: Collection<RoomId>) {
        val changed = locked {
            val added = roomIds.count { it !in left && joined.add(it) }
            trim(joined, maxJoined)
            added > 0
        }
        if (changed) save()
    }

    private suspend fun <T> locked(block: () -> T): T = mutex.withLock {
        if (!loaded) {
            loaded = true
            val dto = file?.read()
            if (dto != null && dto.version == LEFT_ROOMS_FILE_VERSION) {
                dto.left.mapNotNullTo(left) { it.toRoomIdOrNull() }
                dto.joined.mapNotNullTo(joined) { it.toRoomIdOrNull() }
                joined.removeAll(left)
                trim(left, maxLeft)
                trim(joined, maxJoined)
            }
        }
        block()
    }

    private suspend fun save() {
        val file = file ?: return
        file.write { locked { LeftRoomsFileDto(LEFT_ROOMS_FILE_VERSION, left.map { it.value }, joined.map { it.value }) } }
    }

    private fun trim(set: LinkedHashSet<RoomId>, max: Int) {
        if (set.size <= max) return
        val iterator = set.iterator()
        repeat(set.size - max) {
            iterator.next()
            iterator.remove()
        }
    }
}

@Serializable
internal data class LeftRoomsFileDto(
    val version: Int = 0,
    val left: List<String> = emptyList(),
    val joined: List<String> = emptyList(),
)
