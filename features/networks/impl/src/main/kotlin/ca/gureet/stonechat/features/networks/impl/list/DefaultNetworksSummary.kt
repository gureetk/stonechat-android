/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.list

import ca.gureet.stonechat.features.networks.api.BridgeRegistry
import ca.gureet.stonechat.features.networks.api.NetworksCount
import ca.gureet.stonechat.features.networks.api.NetworksSummary
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.di.SessionScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * M13b: counts the Networks screen's Connected and Needs attention rows ([networkSections]: one per login, plus a bridge that
 * cannot be used). Bridges with no login yet (Available) are not counted.
 */
@ContributesBinding(SessionScope::class)
class DefaultNetworksSummary(
    private val registry: BridgeRegistry,
) : NetworksSummary {
    override fun counts(): Flow<NetworksCount> = registry.networks
        .map { networks ->
            // Whether a bridge was added by hand changes only a row's menu, not its section.
            val sections = networkSections(networks, manualBridgeUrls = emptySet())
            NetworksCount(connected = sections.connected.size, needsAttention = sections.needsAttention.size)
        }
        .distinctUntilChanged()
}
