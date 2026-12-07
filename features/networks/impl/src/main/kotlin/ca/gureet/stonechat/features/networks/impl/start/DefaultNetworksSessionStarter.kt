/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.start

import ca.gureet.stonechat.features.networks.api.NetworksSessionStarter
import ca.gureet.stonechat.features.networks.impl.di.NetworksSession
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.MatrixClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map

/** See [NetworksStartup]. Started once per session by `LoggedInFlowNode`. */
@ContributesBinding(SessionScope::class)
@SingleIn(SessionScope::class)
class DefaultNetworksSessionStarter(
    session: NetworksSession,
    matrixClient: MatrixClient,
    dispatchers: CoroutineDispatchers,
    @SessionCoroutineScope sessionCoroutineScope: CoroutineScope,
) : NetworksSessionStarter {
    private val startup = NetworksStartup(
        registry = session.publicRegistry,
        leftRooms = session.leftRooms,
        // Leaving and declining in this app. `isUserInRoom` is false for both.
        leftRoomEvents = matrixClient.roomMembershipObserver.updates.filter { !it.isUserInRoom }.map { it.roomId },
        scope = sessionCoroutineScope,
        workContext = dispatchers.io,
    )

    override fun start() = startup.start()

    override fun requestRefresh() = startup.requestRefresh()
}
