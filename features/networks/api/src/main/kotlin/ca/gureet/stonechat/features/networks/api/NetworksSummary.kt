/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.api

import kotlinx.coroutines.flow.Flow

/** M13b: how many network accounts are connected and how many need attention, by the Networks screen's own sorting. */
data class NetworksCount(
    val connected: Int,
    val needsAttention: Int,
)

/** M13b: the Settings row's second line ("3 connected, 1 needs attention"), from the registry. */
interface NetworksSummary {
    fun counts(): Flow<NetworksCount>
}
