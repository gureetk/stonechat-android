/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.origin

import ca.gureet.stonechat.features.networks.api.ManualTag
import ca.gureet.stonechat.features.networks.impl.persist.SmallJsonFile
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ManualTagStoreTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private fun room(n: Int) = RoomId("!room$n:example.org")

    private fun file() = File(temporaryFolder.root, MANUAL_TAGS_FILE_NAME)

    private fun aStore(maxTags: Int = MANUAL_TAGS_MAX) =
        ManualTagStore(SmallJsonFile(file(), ManualTagsFileDto.serializer(), Dispatchers.IO, MANUAL_TAGS_MAX_FILE_BYTES), maxTags)

    @Test
    fun `tags survive a restart`() = runBlocking<Unit> {
        aStore().apply {
            set(room(1), ManualEntry(ManualTag.Network("whatsapp"), "WhatsApp", "mxc://example.org/wa"))
            set(room(2), ManualEntry(ManualTag.None))
        }
        val reloaded = aStore().apply { load() }
        assertThat(reloaded.tags.value).containsExactly(
            room(1), ManualEntry(ManualTag.Network("whatsapp"), "WhatsApp", "mxc://example.org/wa"),
            room(2), ManualEntry(ManualTag.None),
        )
    }

    @Test
    fun `removing a tag is saved`() = runBlocking<Unit> {
        aStore().apply {
            set(room(1), ManualEntry(ManualTag.None))
            remove(room(1))
        }
        assertThat(aStore().apply { load() }.tags.value).isEmpty()
    }

    @Test
    fun `the oldest tag goes first, also when a file holds more than the limit`() = runBlocking<Unit> {
        val store = aStore(maxTags = 3)
        (1..5).forEach { store.set(room(it), ManualEntry(ManualTag.None)) }
        assertThat(store.tags.value.keys).containsExactly(room(3), room(4), room(5))
        // A file written with a higher limit keeps its newest tags.
        val big = aStore(maxTags = 10)
        (1..10).forEach { big.set(room(it), ManualEntry(ManualTag.None)) }
        assertThat(aStore(maxTags = 3).apply { load() }.tags.value.keys).containsExactly(room(8), room(9), room(10))
    }

    @Test
    fun `a full store at its largest still reads back`() = runBlocking<Unit> {
        val longIcon = "mxc://example.org/" + "a".repeat(MAX_ICON_URL_LENGTH - "mxc://example.org/".length)
        val longName = "😀".repeat(MAX_BRIDGE_TEXT_LENGTH)
        val tags = (1..MANUAL_TAGS_MAX).map { n ->
            ManualTagDto(roomId = "!" + n.toString().padStart(240, 'r') + ":example.org", networkId = longName, name = longName, icon = longIcon)
        }
        // Written once, as the store would write it after its last tag.
        SmallJsonFile(file(), ManualTagsFileDto.serializer(), Dispatchers.IO).write { ManualTagsFileDto(MANUAL_TAGS_FILE_VERSION, tags) }
        assertThat(file().length()).isGreaterThan(MANUAL_TAGS_MAX_FILE_BYTES / 2)
        assertThat(file().length()).isLessThan(MANUAL_TAGS_MAX_FILE_BYTES)
        assertThat(aStore().apply { load() }.tags.value).hasSize(MANUAL_TAGS_MAX)
    }

    @Test
    fun `a bad file, another version or bad entries read as no tags`() = runBlocking<Unit> {
        file().writeText("not json")
        assertThat(aStore().apply { load() }.tags.value).isEmpty()
        file().writeText("""{"version":2,"tags":[{"room":"!room1:example.org","none":true}]}""")
        assertThat(aStore().apply { load() }.tags.value).isEmpty()
        file().writeText(
            """{"version":1,"tags":[
              {"room":"not a room","none":true},
              {"room":"!room2:example.org"},
              {"room":"!room3:example.org","network":"‮"},
              {"room":"!room4:example.org","network":"whats‮app","name":" ","icon":"https://example.org/x"},
              {"room":"!room5:example.org","none":true}
            ]}"""
        )
        val tags = aStore().apply { load() }.tags.value
        // No network and no "none", or a network that cleans to nothing: dropped. A name that cleans to nothing: none.
        assertThat(tags).containsExactly(
            room(4), ManualEntry(ManualTag.Network("whatsapp"), null, null),
            room(5), ManualEntry(ManualTag.None),
        )
    }

    @Test
    fun `a file this version cannot use is kept aside before the first write, not overwritten`() = runBlocking<Unit> {
        val newer = """{"version":2,"tags":[{"room":"!room1:example.org","none":true}]}"""
        file().writeText(newer)
        val store = aStore().apply { load() }
        assertThat(store.tags.value).isEmpty()
        // Nothing written yet: the file is left as it was.
        assertThat(file().readText()).isEqualTo(newer)
        store.set(room(2), ManualEntry(ManualTag.None))
        assertThat(File(temporaryFolder.root, "$MANUAL_TAGS_FILE_NAME.bak").readText()).isEqualTo(newer)
        assertThat(aStore().apply { load() }.tags.value.keys).containsExactly(room(2))
        // A file it can read is simply rewritten, with no copy.
        File(temporaryFolder.root, "$MANUAL_TAGS_FILE_NAME.bak").delete()
        aStore().apply { set(room(3), ManualEntry(ManualTag.None)) }
        assertThat(File(temporaryFolder.root, "$MANUAL_TAGS_FILE_NAME.bak").exists()).isFalse()
    }
}
