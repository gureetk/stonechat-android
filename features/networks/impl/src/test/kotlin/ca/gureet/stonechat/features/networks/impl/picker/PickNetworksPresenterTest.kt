/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.picker

import app.cash.turbine.TurbineTestContext
import ca.gureet.stonechat.features.networks.api.DiscoveryOutcome
import ca.gureet.stonechat.features.networks.api.LoginState
import ca.gureet.stonechat.features.networks.api.RefreshResult
import ca.gureet.stonechat.features.networks.impl.di.FakeNetworksBackend
import ca.gureet.stonechat.features.networks.impl.list.EmptyReason
import ca.gureet.stonechat.features.networks.test.aNetwork
import ca.gureet.stonechat.features.networks.test.aNetworkLogin
import com.google.common.truth.Truth.assertThat
import io.element.android.tests.testutils.test
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Test

private const val WHATSAPP = "https://bridges.example.org/whatsapp"
private const val TELEGRAM = "https://bridges.example.org/telegram"

private suspend fun TurbineTestContext<PickNetworksState>.awaitState(predicate: (PickNetworksState) -> Boolean): PickNetworksState {
    while (true) {
        val state = awaitItem()
        if (predicate(state)) return state
    }
}

class PickNetworksPresenterTest {
    private val connected = aNetwork(bridgeUrl = WHATSAPP)
    private val available = aNetwork(bridgeUrl = TELEGRAM, networkId = "telegram", name = "Telegram", logins = emptyList())

    @Test
    fun `opening the screen refreshes once and shows a tile per bridge`() = runTest {
        val backend = FakeNetworksBackend(listOf(connected, available))
        PickNetworksScreenPresenter(backend).test {
            val state = awaitState { !it.isRefreshing && backend.refreshCount == 1 }
            assertThat(state.tiles.map { it.name to it.status }).containsExactly(
                "WhatsApp" to TileStatus.CONNECTED,
                "Telegram" to TileStatus.AVAILABLE,
            ).inOrder()
            assertThat(state.emptyReason).isNull()
            assertThat(state.anyConnected).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(backend.refreshCount).isEqualTo(1)
    }

    @Test
    fun `a network that connects while the screen is open gets its tick`() = runTest {
        val backend = FakeNetworksBackend(listOf(available))
        PickNetworksScreenPresenter(backend).test {
            awaitState { !it.isRefreshing && backend.refreshCount == 1 }
            backend.networks.value = listOf(available.copy(logins = listOf(aNetworkLogin(state = LoginState.Connected))))
            awaitState { it.tiles.single().status == TileStatus.CONNECTED }
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `with no networks, the empty reason follows the refresh and Retry asks again`() = runTest {
        val backend = FakeNetworksBackend()
        backend.refreshGate = CompletableDeferred()
        backend.refreshResult = RefreshResult(discovery = DiscoveryOutcome.COULD_NOT_ASK)
        PickNetworksScreenPresenter(backend).test {
            assertThat(awaitItem().emptyReason).isEqualTo(EmptyReason.LOADING)
            backend.refreshGate?.complete(Unit)
            val couldNotAsk = awaitState { it.emptyReason == EmptyReason.COULD_NOT_ASK }
            backend.refreshResult = RefreshResult(discovery = DiscoveryOutcome.NONE_PUBLISHED)
            couldNotAsk.eventSink(PickNetworksEvent.Retry)
            awaitState { it.emptyReason == EmptyReason.NONE_PUBLISHED }
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(backend.refreshCount).isEqualTo(2)
    }

    @Test
    fun `a refresh that leaves work asks the session to carry on`() = runTest {
        val backend = FakeNetworksBackend(listOf(connected))
        backend.refreshResult = RefreshResult(discovery = DiscoveryOutcome.FOUND, bridgeCount = 1, spacesPending = 1)
        PickNetworksScreenPresenter(backend).test {
            awaitState { !it.isRefreshing && backend.refreshCount == 1 }
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(backend.requestRefreshCount).isEqualTo(1)
    }
}
