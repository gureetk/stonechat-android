/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.list

import ca.gureet.stonechat.features.networks.api.BridgeReachability
import ca.gureet.stonechat.features.networks.api.LoginState
import ca.gureet.stonechat.features.networks.api.Network
import ca.gureet.stonechat.features.networks.api.NetworkLogin

internal data class NetworkSections(
    val connected: List<NetworkRow>,
    val needsAttention: List<NetworkRow>,
    val available: List<NetworkRow>,
)

/**
 * Sorts the registry's networks into the three groups of the Networks screen (design choice 3 in `app-screens.md`):
 * one row per login under Connected or Needs attention, one row per bridge without a login under Available, and a
 * bridge that cannot be used (unreachable, refusing the token or the user, broken answers) under Needs attention.
 */
internal fun networkSections(networks: List<Network>, manualBridgeUrls: Set<String>): NetworkSections {
    val connected = mutableListOf<NetworkRow>()
    val attention = mutableListOf<NetworkRow>()
    val available = mutableListOf<NetworkRow>()
    for (network in networks) {
        val isManual = network.bridgeUrl in manualBridgeUrls
        val bridgeProblem = network.reachability.toProblemStatus()
        if (network.logins.isEmpty()) {
            val row = network.row(login = null, status = bridgeProblem ?: RowStatus.NOT_CONNECTED, isManual = isManual)
            if (bridgeProblem == null) available += row else attention += row
            continue
        }
        // One row per login ID: a bridge that lists a login twice must not give two rows with the same list key.
        for (login in network.logins.distinctBy { it.id }) {
            val status = bridgeProblem ?: login.state.toRowStatus()
            val row = network.row(login, status, isManual)
            if (status in CONNECTED_STATUSES) connected += row else attention += row
        }
    }
    return NetworkSections(connected, attention, available)
}

private val CONNECTED_STATUSES = setOf(RowStatus.CONNECTED, RowStatus.CONNECTING, RowStatus.RECONNECTING)

private fun BridgeReachability.toProblemStatus(): RowStatus? = when (this) {
    // Not asked yet since the app started: show what was known, as it was.
    BridgeReachability.REACHABLE, BridgeReachability.NOT_CHECKED -> null
    BridgeReachability.UNREACHABLE -> RowStatus.UNREACHABLE
    BridgeReachability.UNAUTHORISED -> RowStatus.UNAUTHORISED
    BridgeReachability.NOT_ALLOWED -> RowStatus.NOT_ALLOWED
    BridgeReachability.ERROR -> RowStatus.BRIDGE_ERROR
}

private fun LoginState.toRowStatus(): RowStatus = when (this) {
    LoginState.Connected -> RowStatus.CONNECTED
    LoginState.Connecting -> RowStatus.CONNECTING
    LoginState.TransientDisconnect -> RowStatus.RECONNECTING
    LoginState.BadCredentials -> RowStatus.SIGNED_OUT
    LoginState.UnknownError, is LoginState.Unknown -> RowStatus.LOGIN_ERROR
}

private fun Network.row(login: NetworkLogin?, status: RowStatus, isManual: Boolean) = NetworkRow(
    bridgeUrl = bridgeUrl,
    networkId = networkId,
    networkName = name,
    iconMxcUrl = iconMxcUrl,
    loginId = login?.id,
    accountName = login?.let { it.name.ifBlank { it.profile.name } }?.takeIf { it.isNotBlank() },
    status = status,
    canConnect = loginFlows.any { it.isSupported },
    isManual = isManual,
)
