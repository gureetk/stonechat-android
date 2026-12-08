/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.origin

import ca.gureet.stonechat.features.networks.impl.persist.SmallJsonFile
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class OriginStoreTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val bot = UserId("@whatsappbot:example.org")
    private val info = BridgeInfo("whatsapp", "WhatsApp", "mxc://example.org/icon", null, null, bot, bot, verified = true)

    private fun room(n: Int) = RoomId("!room$n:example.org")

    private fun file() = File(temporaryFolder.root, ORIGINS_FILE_NAME)

    private fun aStore(maxRooms: Int = ORIGINS_MAX_ROOMS, maxFileBytes: Long = ORIGINS_MAX_FILE_BYTES) =
        OriginStore(SmallJsonFile(file(), OriginsFileDto.serializer(), Dispatchers.IO, ORIGINS_MAX_FILE_BYTES), maxRooms, maxFileBytes)

    @Test
    fun `a check is fresh until it expires`() = runBlocking<Unit> {
        val store = aStore()
        store.put(room(1), OriginCheck(info, checkedAtMs = 1_000, expiresAtMs = 2_000))
        assertThat(store.isFresh(room(1), nowMs = 1_999)).isTrue()
        assertThat(store.isFresh(room(1), nowMs = 2_000)).isFalse()
        assertThat(store.isFresh(room(2), nowMs = 0)).isFalse()
        // An expired answer is still the best known one: the room keeps its badge until it is asked again.
        assertThat(store.foundInfo.value).containsExactly(room(1), info)
    }

    @Test
    fun `none results are kept but give no badge`() = runBlocking<Unit> {
        val store = aStore()
        store.put(room(1), OriginCheck(null, 1, 2))
        assertThat(store.check(room(1))?.info).isNull()
        assertThat(store.foundInfo.value).isEmpty()
    }

    @Test
    fun `results survive a restart`() = runBlocking<Unit> {
        aStore().apply {
            put(room(1), OriginCheck(info, 1, 2))
            put(room(2), OriginCheck(null, 3, 4))
        }
        val reloaded = aStore()
        assertThat(reloaded.check(room(1))).isEqualTo(OriginCheck(info, 1, 2))
        assertThat(reloaded.check(room(2))).isEqualTo(OriginCheck(null, 3, 4))
        assertThat(reloaded.foundInfo.value.keys).containsExactly(room(1))
    }

    @Test
    fun `the oldest check goes first when the store is full`() = runBlocking<Unit> {
        val store = aStore(maxRooms = 3)
        (1..5).forEach { store.put(room(it), OriginCheck(null, it.toLong(), 10)) }
        assertThat(store.check(room(1))).isNull()
        assertThat(store.check(room(2))).isNull()
        assertThat(store.check(room(5))).isNotNull()
        // Asking again moves a room to the end.
        store.put(room(3), OriginCheck(null, 6, 10))
        store.put(room(6), OriginCheck(null, 7, 10))
        assertThat(store.check(room(4))).isNull()
        assertThat(store.check(room(3))).isNotNull()
    }

    @Test
    fun `the store stays under its byte cap`() = runBlocking<Unit> {
        val store = aStore(maxFileBytes = 2_000)
        (1..50).forEach { store.put(room(it), OriginCheck(info, it.toLong(), 10)) }
        assertThat(file().length()).isLessThan(2_000L)
        assertThat(store.check(room(50))).isNotNull()
        assertThat(store.check(room(1))).isNull()
    }

    @Test
    fun `a bad file or another version reads as empty`() = runBlocking<Unit> {
        file().writeText("not json")
        assertThat(aStore().check(room(1))).isNull()
        file().writeText("""{"version":2,"rooms":[{"room":"!room1:example.org","checked":1,"expires":2}]}""")
        assertThat(aStore().check(room(1))).isNull()
        file().writeText("""{"version":1,"rooms":[{"room":"!room1:example.org","checked":1,"expires":2}]}""")
        assertThat(aStore().check(room(1))).isEqualTo(OriginCheck(null, 1, 2))
    }

    @Test
    fun `entries in the file are cleaned like the room's own event`() = runBlocking<Unit> {
        file().writeText(
            """{"version":1,"rooms":[
              {"room":"!room1:example.org","checked":1,"expires":2,
               "found":{"protocol":"whats‮app","icon":"https://example.org/x","bot":"@whatsappbot:example.org","sender":"@whatsappbot:example.org"}},
              {"room":"!room2:example.org","checked":1,"expires":2,"found":{"protocol":"x","bot":"bad","sender":"bad"}},
              {"room":"not a room","checked":1,"expires":2}
            ]}"""
        )
        val store = aStore()
        assertThat(store.check(room(1))?.info?.protocolId).isEqualTo("whatsapp")
        assertThat(store.check(room(1))?.info?.protocolIconMxc).isNull()
        assertThat(store.check(room(2))).isNull()
    }

    @Test
    fun `forgetting a room removes its badge`() = runBlocking<Unit> {
        val store = aStore()
        store.put(room(1), OriginCheck(info, 1, 2))
        store.forget(room(1))
        assertThat(store.check(room(1))).isNull()
        assertThat(store.foundInfo.value).isEmpty()
    }
}
