/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.settings

import ca.gureet.stonechat.features.push.api.PushStatus
import ca.gureet.stonechat.features.push.test.FakePushStatusService
import app.cash.turbine.TurbineTestContext
import ca.gureet.stonechat.features.appearance.test.FakeLauncherIconSummary
import ca.gureet.stonechat.features.networks.api.NetworksCount
import ca.gureet.stonechat.features.networks.api.NetworksSummary
import com.google.common.truth.Truth.assertThat
import io.element.android.compound.theme.Theme
import io.element.android.libraries.preferences.test.InMemoryAppPreferencesStore
import io.element.android.tests.testutils.test
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.test.runTest
import org.junit.Test

private class FakeNetworksSummary(initial: NetworksCount? = null) : NetworksSummary {
    val counts = MutableStateFlow(initial)
    override fun counts(): Flow<NetworksCount> = counts.filterNotNull()
}

private suspend fun TurbineTestContext<StonechatSettingsState>.awaitState(predicate: (StonechatSettingsState) -> Boolean): StonechatSettingsState {
    while (true) {
        val state = awaitItem()
        if (predicate(state)) return state
    }
}

class StonechatSettingsPresenterTest {
    @Test
    fun `nothing stored means Dark and Coral, and no networks line until the registry answers`() = runTest {
        val presenter = StonechatSettingsPresenter(FakeNetworksSummary(), InMemoryAppPreferencesStore(), FakeLauncherIconSummary(), FakePushStatusService())
        presenter.test {
            val state = awaitItem()
            assertThat(state.networks).isNull()
            assertThat(state.theme).isEqualTo(Theme.Dark)
            assertThat(state.isGraphiteIcon).isFalse()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `the counts, the stored theme and the icon are shown`() = runTest {
        val networks = FakeNetworksSummary(NetworksCount(connected = 3, needsAttention = 1))
        val pushStatusService = FakePushStatusService(initialStatus = PushStatus.NotSetUp)
        val presenter = StonechatSettingsPresenter(
            networks,
            InMemoryAppPreferencesStore(theme = Theme.Light.name),
            FakeLauncherIconSummary(graphite = true),
            pushStatusService,
        )
        presenter.test {
            val state = awaitState { it.networks != null && it.theme == Theme.Light }
            assertThat(state.networks).isEqualTo(NetworksCount(3, 1))
            assertThat(state.isGraphiteIcon).isTrue()
            // M14: the Notifications row follows the push status.
            assertThat(state.pushStatus).isEqualTo(PushStatus.NotSetUp)
            pushStatusService.emitStatus(PushStatus.Active("ntfy", null))
            awaitState { it.pushStatus == PushStatus.Active("ntfy", null) }
            networks.counts.value = NetworksCount(connected = 4, needsAttention = 0)
            awaitState { it.networks == NetworksCount(4, 0) }
            cancelAndIgnoreRemainingEvents()
        }
    }
}
