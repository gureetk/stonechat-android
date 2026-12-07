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
}

/** [BridgeDirectory] over the user's homeserver's well-known file and the bridges' provisioning API. */
internal class HttpBridgeDirectory(
    private val serverName: String?,
    private val homeserverUrl: String?,
    private val discovery: BridgeDiscovery,
    private val client: ProvisioningClient,
) : BridgeDirectory {
    override suspend fun discover(): DiscoveryResult = discovery.discover(serverName, homeserverUrl)

    override suspend fun whoami(bridgeUrl: String): BridgeResult<Whoami> = client.whoami(bridgeUrl)
}
