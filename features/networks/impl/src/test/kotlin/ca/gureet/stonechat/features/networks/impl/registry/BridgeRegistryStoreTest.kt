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
import io.element.android.libraries.matrix.api.core.UserId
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

    private fun TestScope.store() = BridgeRegistryStore(file, StandardTestDispatcher(testScheduler))

    private val snapshot = RegistrySnapshot(
        networks = listOf(
            aWhoami(managementRoom = A_MANAGEMENT_ROOM_ID.value, logins = listOf(aLogin(state = LoginState.Unknown("NEW")), aLogin(id = "b", spaceRoomId = null)))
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
        file.writeText("""{"version": 1, "hidden_room_ids": ["not-a-room", "!ok:example.org"], "bot_user_ids": ["nope"], "space_rooms": {"bad": ["!x:example.org"]}}""")
        val loaded = store().load()!!
        assertThat(loaded.hiddenRoomIds.map { it.value }).containsExactly("!ok:example.org")
        assertThat(loaded.botUserIds).isEmpty()
        assertThat(loaded.spaceRooms).isEmpty()
    }
}
