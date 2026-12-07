/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.list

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
import ca.gureet.stonechat.features.networks.impl.client.BridgeError
import ca.gureet.stonechat.features.networks.impl.client.BridgeResult
import ca.gureet.stonechat.features.networks.impl.di.NetworksBackend
import ca.gureet.stonechat.features.networks.impl.di.NetworksSession
import ca.gureet.stonechat.features.networks.impl.di.SessionNetworksBackend
import ca.gureet.stonechat.features.networks.impl.discovery.sanitizeBridgeUrl
import ca.gureet.stonechat.features.networks.impl.manual.AddBridgeResult
import ca.gureet.stonechat.features.networks.impl.manual.MAX_MANUAL_BRIDGES
import dev.zacsweers.metro.Inject
import io.element.android.libraries.architecture.Presenter
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The Networks screen: the bridges on the user's server in three groups, refreshed when the screen opens, with
 * disconnecting, and adding or removing a bridge by its address. See [NetworksScreenPresenter].
 */
@Inject
class NetworksListPresenter(
    session: NetworksSession,
    starter: NetworksSessionStarter,
) : Presenter<NetworksListState> {
    private val presenter = NetworksScreenPresenter(SessionNetworksBackend(session, starter))

    @Composable
    override fun present(): NetworksListState = presenter.present()
}

/** The Networks screen's logic, over [NetworksBackend]. */
internal class NetworksScreenPresenter(
    private val backend: NetworksBackend,
) : Presenter<NetworksListState> {
    @Composable
    override fun present(): NetworksListState {
        val scope = rememberCoroutineScope()
        val networks by backend.networks.collectAsState()
        val manualBridgeUrls by backend.manualBridgeUrls.collectAsState()
        // Refreshes can overlap (the screen's own, then one after a change): the spinner stays until the last one ends.
        var activeRefreshes by remember { mutableIntStateOf(0) }
        val isRefreshing = activeRefreshes > 0
        var lastDiscovery by remember { mutableStateOf<DiscoveryOutcome?>(null) }
        var selectedRow by remember { mutableStateOf<NetworkRow?>(null) }
        var dialog by remember { mutableStateOf<NetworksDialog?>(null) }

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

        LaunchedEffect(Unit) { refresh() }

        val sections = remember(networks, manualBridgeUrls) { networkSections(networks, manualBridgeUrls.toSet()) }

        fun handleEvent(event: NetworksListEvent) {
            when (event) {
                NetworksListEvent.Refresh -> if (!isRefreshing) scope.refresh()
                is NetworksListEvent.SelectRow -> selectedRow = event.row
                NetworksListEvent.CloseSheet -> selectedRow = null
                is NetworksListEvent.AskDisconnect -> {
                    selectedRow = null
                    dialog = NetworksDialog.ConfirmDisconnect(event.row)
                }
                is NetworksListEvent.Disconnect -> {
                    // Only the row the dialog asked about, once: a second tap finds the dialog gone.
                    val pending = dialog as? NetworksDialog.ConfirmDisconnect ?: return
                    if (pending.row != event.row) return
                    val loginId = pending.row.loginId ?: return
                    dialog = NetworksDialog.Working
                    scope.launch {
                        val result = backend.loginApi.logout(pending.row.bridgeUrl, loginId)
                        dialog = if (result is BridgeResult.Success) null else NetworksDialog.Error(NetworksError.DISCONNECT_FAILED)
                        refresh()
                    }
                }
                is NetworksListEvent.RemoveBridge -> {
                    selectedRow = null
                    if (event.row.bridgeUrl !in manualBridgeUrls) return
                    scope.launch {
                        backend.removeManualBridge(event.row.bridgeUrl)
                        refresh()
                    }
                }
                NetworksListEvent.AddBridge -> dialog = NetworksDialog.EnterBridgeAddress()
                is NetworksListEvent.SubmitBridgeAddress -> {
                    // Checked here first, so that nothing is ever confirmed for an address that would be refused.
                    // An address typed without a scheme is taken as https.
                    val typed = event.address.trim().let { if ("://" in it) it else "https://$it" }
                    val url = sanitizeBridgeUrl(typed, allowCleartext = false)
                    dialog = when {
                        url == null -> NetworksDialog.EnterBridgeAddress(event.address, AddressError.NOT_HTTPS_URL)
                        url in manualBridgeUrls || backend.isListed(url) ->
                            NetworksDialog.EnterBridgeAddress(event.address, AddressError.ALREADY_LISTED)
                        // No confirmation for an address that could not be added anyway.
                        manualBridgeUrls.size >= MAX_MANUAL_BRIDGES -> NetworksDialog.EnterBridgeAddress(event.address, AddressError.TOO_MANY)
                        else -> NetworksDialog.ConfirmBridgeAddress(url)
                    }
                }
                is NetworksListEvent.ConfirmBridgeAddress -> {
                    // Only the address the user was shown, once: a second tap finds the dialog gone.
                    val pending = dialog as? NetworksDialog.ConfirmBridgeAddress ?: return
                    if (pending.bridgeUrl != event.bridgeUrl) return
                    dialog = NetworksDialog.Working
                    scope.launch {
                        val result = backend.addManualBridge(pending.bridgeUrl)
                        dialog = result.toDialog(pending.bridgeUrl)
                        if (result is AddBridgeResult.Added) refresh()
                    }
                }
                NetworksListEvent.CloseDialog -> dialog = null
            }
        }

        val isEmpty = networks.isEmpty()
        val emptyReason = when {
            !isEmpty -> null
            isRefreshing || lastDiscovery == null -> EmptyReason.LOADING
            lastDiscovery == DiscoveryOutcome.COULD_NOT_ASK -> EmptyReason.COULD_NOT_ASK
            else -> EmptyReason.NONE_PUBLISHED
        }
        return NetworksListState(
            connected = sections.connected.toImmutableList(),
            needsAttention = sections.needsAttention.toImmutableList(),
            available = sections.available.toImmutableList(),
            isRefreshing = isRefreshing,
            emptyReason = emptyReason,
            selectedRow = selectedRow,
            dialog = dialog,
            eventSink = ::handleEvent,
        )
    }
}

private fun AddBridgeResult.toDialog(address: String): NetworksDialog? = when (this) {
    is AddBridgeResult.Added -> null
    AddBridgeResult.InvalidAddress -> NetworksDialog.EnterBridgeAddress(address, AddressError.NOT_HTTPS_URL)
    AddBridgeResult.AlreadyListed -> NetworksDialog.EnterBridgeAddress(address, AddressError.ALREADY_LISTED)
    AddBridgeResult.TooMany -> NetworksDialog.EnterBridgeAddress(address, AddressError.TOO_MANY)
    AddBridgeResult.OtherHomeserver -> NetworksDialog.Error(NetworksError.OTHER_HOMESERVER)
    is AddBridgeResult.Failed -> NetworksDialog.Error(
        when (error) {
            BridgeError.Unreachable, BridgeError.TimedOut -> NetworksError.CANNOT_REACH
            BridgeError.Unauthorised -> NetworksError.SIGN_IN_REFUSED
            is BridgeError.NotAllowed -> NetworksError.NOT_ALLOWED
            BridgeError.NotSupported, BridgeError.MalformedAnswer, is BridgeError.NotFound -> NetworksError.NOT_A_BRIDGE
            else -> NetworksError.UNKNOWN
        }
    )
}
