/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.start

import ca.gureet.stonechat.features.networks.api.DiscoveryOutcome
import ca.gureet.stonechat.features.networks.api.NetworkBadge
import ca.gureet.stonechat.features.networks.api.RefreshResult
import ca.gureet.stonechat.features.networks.impl.registry.LeftRoomMemory
import ca.gureet.stonechat.features.networks.impl.registry.room
import ca.gureet.stonechat.features.networks.test.FakeBridgeRegistry
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NetworksStartupTest {
    private val done = RefreshResult(discovery = DiscoveryOutcome.FOUND, bridgeCount = 1)
    private val pending = RefreshResult(discovery = DiscoveryOutcome.FOUND, bridgeCount = 1, spacesPending = 1)
    private val waitingForSpace = RefreshResult(discovery = DiscoveryOutcome.FOUND, bridgeCount = 1, loginsWithoutSpace = 1)
    private val badge = NetworkBadge(networkId = "whatsapp", name = "WhatsApp", iconMxcUrl = null)

    private val leftEvents = MutableSharedFlow<RoomId>()
    private val leftRooms = LeftRoomMemory(file = null)

    private fun TestScope.aStartup(registry: FakeBridgeRegistry) = NetworksStartup(
        registry = registry,
        leftRooms = leftRooms,
        leftRoomEvents = leftEvents,
        scope = backgroundScope,
        config = StartupConfig(retryDelaysMs = listOf(100, 200, 300), newChatsDebounceMs = 50),
    )

    @Test
    fun `start refreshes once, and starting again does nothing`() = runTest {
        val registry = FakeBridgeRegistry(refreshResult = { done })
        val startup = aStartup(registry)
        startup.start()
        startup.start()
        runCurrent()
        advanceTimeBy(10_000)
        assertThat(registry.refreshCount).isEqualTo(1)
        assertThat(registry.membershipRefreshCount).isEqualTo(0)
    }

    @Test
    fun `while work is left, membership passes follow with pauses, up to the cap`() = runTest {
        val registry = FakeBridgeRegistry(refreshResult = { pending })
        aStartup(registry).start()
        runCurrent()
        assertThat(registry.refreshCount).isEqualTo(1)
        advanceTimeBy(101)
        assertThat(registry.membershipRefreshCount).isEqualTo(1)
        advanceTimeBy(10_000)
        assertThat(registry.membershipRefreshCount).isEqualTo(3)
        assertThat(registry.refreshCount).isEqualTo(1)
    }

    @Test
    fun `chats of a big community that never arrive stop the retries at the cap`() = runTest {
        // M7: a community lists sub-groups the user is not in; they stay "waiting for invite" for good.
        val registry = FakeBridgeRegistry(refreshResult = { done.copy(chatsWaitingForInvite = 5_000) })
        aStartup(registry).start()
        advanceTimeBy(60_000)
        assertThat(registry.refreshCount).isEqualTo(1)
        assertThat(registry.membershipRefreshCount).isEqualTo(3)
    }

    @Test
    fun `a login still without its space gets full refreshes`() = runTest {
        val registry = FakeBridgeRegistry(refreshResult = { waitingForSpace })
        aStartup(registry).start()
        advanceTimeBy(10_000)
        assertThat(registry.refreshCount).isEqualTo(4)
        assertThat(registry.membershipRefreshCount).isEqualTo(0)
    }

    @Test
    fun `a room the user leaves is remembered`() = runTest {
        aStartup(FakeBridgeRegistry(refreshResult = { done })).start()
        runCurrent()
        leftEvents.emit(room(1))
        runCurrent()
        assertThat(leftRooms.isLeft(room(1))).isTrue()
    }

    @Test
    fun `new bridge chats lead to a membership pass, after a quiet moment`() = runTest {
        val registry = FakeBridgeRegistry(roomBadges = mapOf(room(1) to badge), refreshResult = { done })
        aStartup(registry).start()
        runCurrent()
        assertThat(registry.membershipRefreshCount).isEqualTo(0)
        registry.roomBadges.value = mapOf(room(1) to badge, room(2) to badge)
        runCurrent()
        registry.roomBadges.value = mapOf(room(1) to badge, room(2) to badge, room(3) to badge)
        runCurrent()
        advanceTimeBy(51)
        assertThat(registry.membershipRefreshCount).isEqualTo(1)
    }

    @Test
    fun `a refresh request runs a full refresh`() = runTest {
        val registry = FakeBridgeRegistry(refreshResult = { done })
        val startup = aStartup(registry)
        startup.start()
        runCurrent()
        startup.requestRefresh()
        runCurrent()
        assertThat(registry.refreshCount).isEqualTo(2)
    }

    @Test
    fun `a refresh request while a refresh is still running asks the registry again`() = runTest {
        val gate = CompletableDeferred<Unit>()
        var calls = 0
        val registry = FakeBridgeRegistry(
            refreshResult = {
                if (calls++ == 0) gate.await()
                done
            }
        )
        val startup = aStartup(registry)
        startup.start()
        runCurrent()
        assertThat(registry.refreshCount).isEqualTo(1)
        // A login completes while the first refresh is still running: the registry is asked again (and itself runs a new
        // pass rather than handing back the running one; see DefaultBridgeRegistryTest).
        startup.requestRefresh()
        runCurrent()
        assertThat(registry.refreshCount).isEqualTo(2)
    }

    @Test
    fun `a cancelled refresh ends the retries`() = runTest {
        val registry = FakeBridgeRegistry(refreshResult = { pending.copy(cancelled = true) })
        aStartup(registry).start()
        runCurrent()
        advanceTimeBy(10_000)
        assertThat(registry.refreshCount).isEqualTo(1)
        assertThat(registry.membershipRefreshCount).isEqualTo(0)
    }

    @Test
    fun `a refresh request before start starts`() = runTest {
        val registry = FakeBridgeRegistry(refreshResult = { done })
        aStartup(registry).requestRefresh()
        runCurrent()
        assertThat(registry.refreshCount).isEqualTo(1)
    }

    @Test
    fun `a failing registry does not stop the loops`() = runTest {
        var calls = 0
        val registry = FakeBridgeRegistry(refreshResult = { if (calls++ == 0) error("boom") else done })
        val startup = aStartup(registry)
        startup.start()
        runCurrent()
        startup.requestRefresh()
        runCurrent()
        assertThat(registry.refreshCount).isEqualTo(2)
    }

    @Test
    fun `a refresh request during the first refresh's retries is not lost`() = runTest {
        val registry = FakeBridgeRegistry(refreshResult = { pending })
        val startup = aStartup(registry)
        startup.start()
        runCurrent()
        assertThat(registry.refreshCount).isEqualTo(1)
        startup.requestRefresh()
        runCurrent()
        assertThat(registry.refreshCount).isEqualTo(2)
    }
}
