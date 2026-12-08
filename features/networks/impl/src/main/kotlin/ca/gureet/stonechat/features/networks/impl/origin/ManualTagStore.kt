/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.origin

import ca.gureet.stonechat.features.networks.api.ManualTag
import ca.gureet.stonechat.features.networks.impl.client.toRoomIdOrNull
import ca.gureet.stonechat.features.networks.impl.persist.SmallJsonFile
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import timber.log.Timber

private const val TAG = "StonechatOrigins"

internal const val MANUAL_TAGS_FILE_NAME = "stonechat-origin-manual.json"
internal const val MANUAL_TAGS_FILE_VERSION = 1
internal const val MANUAL_TAGS_MAX = 2_000
/**
 * Read cap of the file. [MANUAL_TAGS_MAX] tags at their largest (a 255-character room ID, a 512-character icon URL, a
 * 32-character name and network ID at 4 bytes a character, the keys and punctuation) are about 2.2 MiB, so a full file
 * always reads back: a file over the cap would read as empty, and the next write would lose every tag.
 */
internal const val MANUAL_TAGS_MAX_FILE_BYTES = 3L * 1024L * 1024L

/**
 * A manual tag with the network's name and icon as they were when the user picked it, so the badge can still be drawn
 * when that network is no longer found anywhere else.
 */
internal data class ManualEntry(
    val tag: ManualTag,
    val name: String? = null,
    val iconMxcUrl: String? = null,
)

/**
 * The user's own network tags on rooms (M7 brief, Part 5). The user's data, not a cache: the file is in the session's
 * files directory, next to the memory of left rooms. At most [maxTags]; the oldest goes first. Local to this device.
 */
internal class ManualTagStore(
    private val file: SmallJsonFile<ManualTagsFileDto>?,
    private val maxTags: Int = MANUAL_TAGS_MAX,
) {
    private val mutex = Mutex()
    private var loaded = false

    /** The file was there but not used (unreadable, or another version): it is moved aside before the first write. */
    private var keepAsideBeforeWrite = false
    private val entries = LinkedHashMap<RoomId, ManualEntry>()
    private val state = MutableStateFlow<Map<RoomId, ManualEntry>>(emptyMap())

    val tags: StateFlow<Map<RoomId, ManualEntry>> = state.asStateFlow()

    suspend fun load() = locked { }

    suspend fun set(roomId: RoomId, entry: ManualEntry) {
        locked {
            entries.remove(roomId)
            entries[roomId] = entry
            val iterator = entries.entries.iterator()
            var extra = entries.size - maxTags
            while (extra > 0 && iterator.hasNext()) {
                iterator.next()
                iterator.remove()
                extra--
            }
            state.value = entries.toMap()
        }
        save()
    }

    suspend fun remove(roomId: RoomId) {
        val removed = locked { (entries.remove(roomId) != null).also { if (it) state.value = entries.toMap() } }
        if (removed) save()
    }

    private suspend fun <T> locked(block: () -> T): T = mutex.withLock {
        if (!loaded) {
            loaded = true
            // The newest tags are last in the file; at most maxTags of them are kept.
            val read = file?.read()
            // The user typed these and they cannot be worked out again: a file this version cannot use is kept aside.
            keepAsideBeforeWrite = read?.version != MANUAL_TAGS_FILE_VERSION && file?.exists() == true
            read?.takeIf { it.version == MANUAL_TAGS_FILE_VERSION }?.tags?.takeLast(maxTags)?.forEach { dto ->
                val roomId = dto.roomId.toRoomIdOrNull() ?: return@forEach
                val tag = when {
                    dto.none -> ManualTag.None
                    else -> dto.networkId?.let(::cleanBridgeText)?.takeIf { it.isNotEmpty() }?.let { ManualTag.Network(it) } ?: return@forEach
                }
                val name = dto.name?.let(::cleanBridgeText)?.takeIf { it.isNotEmpty() }
                entries[roomId] = ManualEntry(tag, name, dto.icon?.let(::cleanIconUrl))
            }
            state.value = entries.toMap()
        }
        block()
    }

    private suspend fun save() {
        val file = file ?: return
        if (locked { keepAsideBeforeWrite.also { keepAsideBeforeWrite = false } }) {
            if (file.moveAside()) Timber.tag(TAG).w("$MANUAL_TAGS_FILE_NAME could not be used: kept as .bak")
        }
        file.write {
            locked {
                ManualTagsFileDto(
                    version = MANUAL_TAGS_FILE_VERSION,
                    tags = entries.map { (roomId, entry) ->
                        ManualTagDto(
                            roomId = roomId.value,
                            networkId = (entry.tag as? ManualTag.Network)?.networkId,
                            none = entry.tag == ManualTag.None,
                            name = entry.name,
                            icon = entry.iconMxcUrl,
                        )
                    },
                )
            }
        }
    }
}

@Serializable
internal data class ManualTagsFileDto(
    val version: Int = 0,
    val tags: List<ManualTagDto> = emptyList(),
)

@Serializable
internal data class ManualTagDto(
    @SerialName("room") val roomId: String,
    @SerialName("network") val networkId: String? = null,
    val none: Boolean = false,
    val name: String? = null,
    val icon: String? = null,
)
