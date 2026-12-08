/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.registry

import ca.gureet.stonechat.features.networks.api.BridgeReachability
import ca.gureet.stonechat.features.networks.api.LoginState
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BridgeRegistryStoreTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val file by lazy { File(temporaryFolder.root, "cache/$REGISTRY_FILE_NAME") }

    private fun TestScope.store(allowCleartext: Boolean = false) = BridgeRegistryStore(file, StandardTestDispatcher(testScheduler), allowCleartext)

    private val snapshot = RegistrySnapshot(
        networks = listOf(
            aWhoami(
                managementRoom = A_MANAGEMENT_ROOM_ID.value,
                logins = listOf(aLogin(state = LoginState.Unknown("NEW")), aLogin(id = "b", spaceRoomId = null)),
            )
                .toNetwork(A_BRIDGE_URL),
        ),
        hiddenRoomIds = setOf(A_MANAGEMENT_ROOM_ID),
        botUserIds = setOf(UserId("@whatsappbot:example.org")),
        spaceRooms = mapOf(A_SPACE_ID to listOf(room(1), room(2))),
    )

    @Test
    fun `round trip`() = runTest {
        store().save(snapshot)
        val loaded = store().load()!!
        assertThat(loaded.hiddenRoomIds).isEqualTo(snapshot.hiddenRoomIds)
        assertThat(loaded.botUserIds).isEqualTo(snapshot.botUserIds)
        assertThat(loaded.spaceRooms).isEqualTo(snapshot.spaceRooms)
        // Everything but reachability, which is not saved.
        assertThat(loaded.networks).isEqualTo(snapshot.networks.map { it.copy(reachability = BridgeReachability.NOT_CHECKED) })
    }

    @Test
    fun `the nested index round trips, rooms not badged kept per network`() = runTest {
        val nested = NestedIndex(
            spaces = mapOf(room(4) to "whatsapp"),
            notBadged = mapOf("whatsapp" to setOf(room(4), room(5)), "signal" to setOf(room(6))),
        )
        store().save(snapshot.copy(nested = nested))
        assertThat(store().load()!!.nested).isEqualTo(nested)
    }

    @Test
    fun `nested rooms saved before the second audit give no badge after an update`() = runTest {
        file.parentFile!!.mkdirs()
        file.writeText(
            """{"version":1,"networks":[],"hidden_room_ids":[],"nested_rooms":{"!old:example.org":"whatsapp"},""" +
                """"nested_spaces":{"!community:example.org":"whatsapp"}}"""
        )
        val loaded = store().load()!!
        assertThat(loaded.nested).isEqualTo(NestedIndex(spaces = mapOf(RoomId("!community:example.org") to "whatsapp")))
        assertThat(file.readText()).contains("nested_rooms")
        store().save(loaded)
        assertThat(file.readText()).doesNotContain("nested_rooms")
    }

    @Test
    fun `a file over the size cap is not read`() = runTest {
        file.parentFile!!.mkdirs()
        file.writeText("""{"version":1,"networks":[],"hidden_room_ids":[],"pad":"""" + " ".repeat(REGISTRY_MAX_FILE_BYTES.toInt()) + "\"}")
        assertThat(store().load()).isNull()
    }

    @Test
    fun `no file loads nothing`() = runTest {
        assertThat(store().load()).isNull()
    }

    @Test
    fun `a corrupted file is ignored`() = runTest {
        file.parentFile!!.mkdirs()
        file.writeText("{\"version\": 1, \"networks\": [{\"bridge_url\": 3")
        assertThat(store().load()).isNull()
        file.writeText("\u0000\u0001 not json")
        assertThat(store().load()).isNull()
    }

    @Test
    fun `an unknown version is ignored`() = runTest {
        store().save(snapshot)
        file.writeText(file.readText().replace("\"version\":1", "\"version\":99"))
        assertThat(file.readText()).contains("\"version\":99")
        assertThat(store().load()).isNull()
    }

    @Test
    fun `bad IDs in the file are dropped, not thrown`() = runTest {
        file.parentFile!!.mkdirs()
        file.writeText(
            """{"version": 1, "hidden_room_ids": ["not-a-room", "!ok:example.org"], "bot_user_ids": ["nope"], "space_rooms": {"bad": ["!x:example.org"]}}"""
        )
        val loaded = store().load()!!
        assertThat(loaded.hiddenRoomIds.map { it.value }).containsExactly("!ok:example.org")
        assertThat(loaded.botUserIds).isEmpty()
        assertThat(loaded.spaceRooms).isEmpty()
    }

    @Test
    fun `a saved bridge URL that discovery would refuse now is dropped`() = runTest {
        val unsafe = listOf("http://bridges.example.org/a", "https://user:secret@bridges.example.org/b", "https://bridges.example.org/../c")
        store(allowCleartext = true).save(snapshot.copy(networks = unsafe.map { aWhoami().toNetwork(it) } + snapshot.networks))
        assertThat(store(allowCleartext = false).load()!!.networks.map { it.bridgeUrl }).containsExactly(A_BRIDGE_URL)
        // A debug build keeps the cleartext one.
        assertThat(store(allowCleartext = true).load()!!.networks.map { it.bridgeUrl })
            .containsExactly("http://bridges.example.org/a", A_BRIDGE_URL)
    }

    @Test
    fun `saves at the same time leave one whole file`() = runBlocking {
        val store = BridgeRegistryStore(file, Dispatchers.IO, allowCleartext = false)
        val snapshots = (1..20).map { n -> snapshot.copy(spaceRooms = mapOf(A_SPACE_ID to (1..n).map { room(it) })) }
        snapshots.map { async(Dispatchers.IO) { store.save(it) } }.awaitAll()
        val loaded = store.load()!!
        assertThat(snapshots.map { it.spaceRooms }).contains(loaded.spaceRooms)
        assertThat(File(file.parentFile, "${file.name}.tmp").exists()).isFalse()
    }

    @Test
    fun `a save that cannot finish keeps the old file`() = runTest {
        store().save(snapshot)
        val before = file.readText()
        // A directory where the temporary file should go makes the write fail.
        File(file.parentFile, "${file.name}.tmp").mkdirs()
        store().save(snapshot.copy(hiddenRoomIds = emptySet()))
        assertThat(file.readText()).isEqualTo(before)
    }
}
