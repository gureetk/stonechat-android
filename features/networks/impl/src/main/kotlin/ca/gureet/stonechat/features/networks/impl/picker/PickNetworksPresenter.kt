/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.picker

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import ca.gureet.stonechat.features.networks.api.DiscoveryOutcome
import ca.gureet.stonechat.features.networks.api.NetworksSessionStarter
import ca.gureet.stonechat.features.networks.impl.di.NetworksBackend
import ca.gureet.stonechat.features.networks.impl.di.NetworksSession
import ca.gureet.stonechat.features.networks.impl.di.SessionNetworksBackend
import ca.gureet.stonechat.features.networks.impl.list.EmptyReason
import ca.gureet.stonechat.features.networks.impl.list.networkSections
import dev.zacsweers.metro.Inject
import io.element.android.libraries.architecture.Presenter
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** "Choose your networks": the bridges as tiles, refreshed when the screen opens. See [PickNetworksScreenPresenter]. */
@Inject
class PickNetworksPresenter(
    session: NetworksSession,
    starter: NetworksSessionStarter,
) : Presenter<PickNetworksState> {
    private val presenter = PickNetworksScreenPresenter(SessionNetworksBackend(session, starter))

    @Composable
    override fun present(): PickNetworksState = presenter.present()
}

/** The grid's logic, over [NetworksBackend]. It reads the same data as the Networks list. */
internal class PickNetworksScreenPresenter(
    private val backend: NetworksBackend,
) : Presenter<PickNetworksState> {
    @Composable
    override fun present(): PickNetworksState {
        val scope = rememberCoroutineScope()
        val networks by backend.networks.collectAsState()
        val manualBridgeUrls by backend.manualBridgeUrls.collectAsState()
        // Refreshes can overlap (this screen's own, then Retry): the spinner stays until the last one ends.
        var activeRefreshes by remember { mutableIntStateOf(0) }
        val isRefreshing = activeRefreshes > 0
        var lastDiscovery by remember { mutableStateOf<DiscoveryOutcome?>(null) }

        fun CoroutineScope.refresh() = launch {
            activeRefreshes++
            try {
                val result = backend.refresh()
                lastDiscovery = result.discovery
                // Spaces just joined and chats still to accept: let the session's loop finish the job.
                if (result.needsAnotherRefresh) backend.requestRefresh()
            } finally {
                activeRefreshes--
            }
        }

        // Runs again each time the screen comes back from a sign-in, so a network that just connected gets its tick.
        LaunchedEffect(Unit) { refresh() }

        val tiles = remember(networks, manualBridgeUrls) {
            pickerTiles(networks, networkSections(networks, manualBridgeUrls.toSet())).toImmutableList()
        }
        val emptyReason = when {
            networks.isNotEmpty() -> null
            isRefreshing || lastDiscovery == null -> EmptyReason.LOADING
            lastDiscovery == DiscoveryOutcome.COULD_NOT_ASK -> EmptyReason.COULD_NOT_ASK
            else -> EmptyReason.NONE_PUBLISHED
        }

        fun handleEvent(event: PickNetworksEvent) {
            when (event) {
                PickNetworksEvent.Retry -> if (!isRefreshing) scope.refresh()
            }
        }

        return PickNetworksState(
            tiles = tiles,
            isRefreshing = isRefreshing,
            emptyReason = emptyReason,
            eventSink = ::handleEvent,
        )
    }
}
