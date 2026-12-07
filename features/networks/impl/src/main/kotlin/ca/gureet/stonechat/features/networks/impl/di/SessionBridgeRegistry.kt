/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.di

import ca.gureet.stonechat.features.networks.api.BridgeRegistry
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.di.SessionScope

/** The session's one [BridgeRegistry], built by [NetworksSession]. */
@ContributesBinding(SessionScope::class)
@SingleIn(SessionScope::class)
class SessionBridgeRegistry(
    session: NetworksSession,
) : BridgeRegistry by session.publicRegistry
