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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import ca.gureet.stonechat.features.networks.api.DiscoveryOutcome
import ca.gureet.stonechat.features.networks.api.NetworksSessionStarter
import ca.gureet.stonechat.features.networks.impl.client.BridgeError
import ca.gureet.stonechat.features.networks.impl.client.BridgeResult
import ca.gureet.stonechat.features.networks.impl.di.NetworksSession
import ca.gureet.stonechat.features.networks.impl.discovery.sanitizeBridgeUrl
import ca.gureet.stonechat.features.networks.impl.manual.AddBridgeResult
import dev.zacsweers.metro.Inject
import io.element.android.libraries.architecture.Presenter
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * The Networks screen: the bridges on the user's server in three groups, refreshed when the screen opens, with
 * disconnecting, and adding or removing a bridge by its address.
 */
@Inject
class NetworksListPresenter(
    private val session: NetworksSession,
    private val starter: NetworksSessionStarter,
) : Presenter<NetworksListState> {
    @Composable
    override fun present(): NetworksListState {
        val scope = rememberCoroutineScope()
        val networks by session.registry.networks.collectAsState()
        val manualBridgeUrls by session.manualBridges.bridgeUrls.collectAsState()
        var isRefreshing by remember { mutableStateOf(false) }
        var lastDiscovery by remember { mutableStateOf<DiscoveryOutcome?>(null) }
        var selectedRow by remember { mutableStateOf<NetworkRow?>(null) }
        var dialog by remember { mutableStateOf<NetworksDialog?>(null) }

        fun CoroutineScope.refresh() = launch {
            isRefreshing = true
            try {
                val result = session.registry.refresh()
                lastDiscovery = result.discovery
                // Spaces just joined and chats still to accept: let the session's loop finish the job.
                if (result.needsAnotherRefresh) starter.requestRefresh()
            } finally {
                isRefreshing = false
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
                    val loginId = event.row.loginId ?: return
                    dialog = NetworksDialog.Working
                    scope.launch {
                        val result = session.provisioningClient.logout(event.row.bridgeUrl, loginId)
                        dialog = if (result is BridgeResult.Success) null else NetworksDialog.Error(NetworksError.DISCONNECT_FAILED)
                        refresh()
                    }
                }
                is NetworksListEvent.RemoveBridge -> {
                    selectedRow = null
                    scope.launch {
                        session.manualBridges.remove(event.row.bridgeUrl)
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
                        url in manualBridgeUrls || session.discoveredBridges.contains(url) ->
                            NetworksDialog.EnterBridgeAddress(event.address, AddressError.ALREADY_LISTED)
                        else -> NetworksDialog.ConfirmBridgeAddress(url)
                    }
                }
                is NetworksListEvent.ConfirmBridgeAddress -> {
                    dialog = NetworksDialog.Working
                    scope.launch {
                        val result = session.manualBridges.add(
                            address = event.bridgeUrl,
                            whoami = { session.provisioningClient.whoami(it) },
                            isPublished = session.discoveredBridges::contains,
                        )
                        dialog = result.toDialog(event.bridgeUrl)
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
