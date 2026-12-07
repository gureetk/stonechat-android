/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.registry

import ca.gureet.stonechat.features.networks.impl.client.BridgeResult
import ca.gureet.stonechat.features.networks.impl.client.ProvisioningClient
import ca.gureet.stonechat.features.networks.impl.client.Whoami
import ca.gureet.stonechat.features.networks.impl.discovery.BridgeDiscovery
import ca.gureet.stonechat.features.networks.impl.discovery.DiscoveryResult

/** What the registry asks the bridges. Split out so the registry can be tested without HTTP. */
internal interface BridgeDirectory {
    suspend fun discover(): DiscoveryResult
    suspend fun whoami(bridgeUrl: String): BridgeResult<Whoami>

    /** Bridge URLs the user added by hand. [discover] already includes them when the homeserver answered. */
    suspend fun manualBridgeUrls(): List<String> = emptyList()
}

/** [BridgeDirectory] over the user's homeserver's well-known file and the bridges' provisioning API. */
internal class HttpBridgeDirectory(
    private val serverName: String?,
    private val homeserverUrl: String?,
    private val discovery: BridgeDiscovery,
    private val client: ProvisioningClient,
    private val manualBridges: suspend () -> List<String> = { emptyList() },
) : BridgeDirectory {
    override suspend fun discover(): DiscoveryResult = mergeManualBridges(discovery.discover(serverName, homeserverUrl), manualBridges())

    override suspend fun manualBridgeUrls(): List<String> = manualBridges()

    override suspend fun whoami(bridgeUrl: String): BridgeResult<Whoami> = client.whoami(bridgeUrl)
}

/**
 * Adds the bridges the user added by hand to what the homeserver published. "Could not ask" stays as it is, so that
 * known bridges are kept; the registry then refreshes only the manual ones.
 */
internal fun mergeManualBridges(result: DiscoveryResult, manual: List<String>): DiscoveryResult = when (result) {
    is DiscoveryResult.Found -> DiscoveryResult.Found((result.bridgeUrls + manual).distinct())
    DiscoveryResult.NonePublished -> if (manual.isEmpty()) result else DiscoveryResult.Found(manual.distinct())
    DiscoveryResult.CouldNotAsk -> result
}
