/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.registry

import ca.gureet.stonechat.features.networks.impl.persist.DEFAULT_MAX_FILE_BYTES
import ca.gureet.stonechat.features.networks.impl.persist.SmallJsonFile
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LeftRoomMemoryTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val file get() = File(temporaryFolder.root, LEFT_ROOMS_FILE_NAME)

    private fun TestScope.aMemory(maxLeft: Int = 10_000, maxJoined: Int = 20_000) = LeftRoomMemory(
        SmallJsonFile(file, LeftRoomsFileDto.serializer(), StandardTestDispatcher(testScheduler)),
        maxLeft = maxLeft,
        maxJoined = maxJoined,
    )

    @Test
    fun `a left room is remembered across restarts`() = runTest {
        aMemory().rememberLeft(listOf(room(1)))
        val reloaded = aMemory()
        assertThat(reloaded.isLeft(room(1))).isTrue()
        assertThat(reloaded.isLeft(room(2))).isFalse()
    }

    @Test
    fun `leaving a joined room moves it from joined to left`() = runTest {
        val memory = aMemory()
        memory.rememberJoined(listOf(room(1)))
        assertThat(memory.wasJoined(room(1))).isTrue()
        memory.rememberLeft(listOf(room(1)))
        assertThat(memory.wasJoined(room(1))).isFalse()
        assertThat(memory.isLeft(room(1))).isTrue()
    }

    @Test
    fun `a left room is not recorded as joined`() = runTest {
        val memory = aMemory()
        memory.rememberLeft(listOf(room(1)))
        memory.rememberJoined(listOf(room(1)))
        assertThat(memory.wasJoined(room(1))).isFalse()
        assertThat(memory.isLeft(room(1))).isTrue()
    }

    @Test
    fun `the oldest entries are dropped past the cap`() = runTest {
        val memory = aMemory(maxLeft = 2)
        memory.rememberLeft(listOf(room(1), room(2)))
        memory.rememberLeft(listOf(room(3)))
        assertThat(memory.leftRoomIds()).containsExactly(room(2), room(3))
    }

    @Test
    fun `the oldest joined entries are dropped past their cap`() = runTest {
        val memory = aMemory(maxJoined = 2)
        memory.rememberJoined(listOf(room(1), room(2)))
        memory.rememberJoined(listOf(room(3)))
        assertThat(memory.wasJoined(room(1))).isFalse()
        assertThat(memory.wasJoined(room(2))).isTrue()
        assertThat(memory.wasJoined(room(3))).isTrue()
    }

    @Test
    fun `a full file with the longest room IDs Matrix allows still reads back`() = runTest {
        fun longId(prefix: String, n: Int) = RoomId("!" + "$prefix$n".padEnd(240, 'x') + ":example.org")
        val file = File(temporaryFolder.root, LEFT_ROOMS_FILE_NAME)
        val writer = LeftRoomMemory(
            SmallJsonFile(file, LeftRoomsFileDto.serializer(), StandardTestDispatcher(testScheduler), maxBytes = LEFT_ROOMS_MAX_FILE_BYTES),
        )
        writer.rememberLeft((1..10_000).map { longId("l", it) })
        writer.rememberJoined((1..20_000).map { longId("j", it) })
        assertThat(file.length()).isGreaterThan(DEFAULT_MAX_FILE_BYTES)
        assertThat(file.length()).isAtMost(LEFT_ROOMS_MAX_FILE_BYTES)
        val reader = LeftRoomMemory(
            SmallJsonFile(file, LeftRoomsFileDto.serializer(), StandardTestDispatcher(testScheduler), maxBytes = LEFT_ROOMS_MAX_FILE_BYTES),
        )
        assertThat(reader.isLeft(longId("l", 1))).isTrue()
        assertThat(reader.wasJoined(longId("j", 20_000))).isTrue()
    }

    @Test
    fun `a broken or unknown file starts empty and is replaced on the next change`() = runTest {
        file.writeText("{broken")
        val memory = aMemory()
        assertThat(memory.leftRoomIds()).isEmpty()
        memory.rememberLeft(listOf(room(4)))
        assertThat(aMemory().isLeft(room(4))).isTrue()

        file.writeText("""{"version":99,"left":["!room5:example.org"]}""")
        assertThat(aMemory().isLeft(room(5))).isFalse()
    }

    @Test
    fun `entries that are not room IDs are ignored`() = runTest {
        file.writeText("""{"version":1,"left":["not a room","!room6:example.org"],"joined":[]}""")
        assertThat(aMemory().leftRoomIds()).containsExactly(room(6))
    }

    @Test
    fun `only room IDs are written to the file`() = runTest {
        aMemory().rememberLeft(listOf(room(7)))
        val saved = Json.parseToJsonElement(file.readText()).jsonObject
        assertThat(saved.keys).containsAtLeast("version", "left")
        assertThat(saved.keys - setOf("version", "left", "joined")).isEmpty()
        assertThat(saved["left"].toString()).isEqualTo("""["!room7:example.org"]""")
    }
}
