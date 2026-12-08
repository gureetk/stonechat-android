/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.di

import ca.gureet.stonechat.features.networks.api.BridgeRegistry
import ca.gureet.stonechat.features.networks.impl.discovery.DiscoveredBridges
import ca.gureet.stonechat.features.networks.impl.manual.MANUAL_BRIDGES_FILE_NAME
import ca.gureet.stonechat.features.networks.impl.manual.ManualBridges
import ca.gureet.stonechat.features.networks.impl.manual.ManualBridgesFileDto
import ca.gureet.stonechat.features.networks.impl.persist.SmallJsonFile
import ca.gureet.stonechat.features.networks.impl.registry.DefaultBridgeRegistry
import ca.gureet.stonechat.features.networks.impl.registry.LEFT_ROOMS_FILE_NAME
import ca.gureet.stonechat.features.networks.impl.registry.LEFT_ROOMS_MAX_FILE_BYTES
import ca.gureet.stonechat.features.networks.impl.registry.LeftRoomMemory
import ca.gureet.stonechat.features.networks.impl.registry.LeftRoomsFileDto
import ca.gureet.stonechat.features.networks.impl.sdk.createBridgeHttpClient
import ca.gureet.stonechat.features.networks.impl.sdk.createBridgeRegistry
import ca.gureet.stonechat.features.networks.impl.sdk.createProvisioningClient
import ca.gureet.stonechat.features.networks.impl.sdk.createRoomOrigins
import ca.gureet.stonechat.features.networks.impl.origin.DefaultRoomOrigins
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.core.meta.BuildMeta
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.sessionstorage.api.SessionStore
import kotlinx.coroutines.CoroutineScope
import okhttp3.OkHttpClient
import java.io.File

/**
 * Everything of the networks feature that exists once per session, built once.
 *
 * One [DiscoveredBridges] is shared by the registry's discovery, the provisioning client and the manual bridges, so
 * that the client only ever calls a bridge the homeserver listed in this run or the user added and confirmed.
 * The left-room memory and the manual bridges live in the session's files directory, so Clear cache does not undo
 * them; the registry's own index lives in the cache directory, as in M3.
 */
@SingleIn(SessionScope::class)
@Inject
class NetworksSession(
    matrixClient: MatrixClient,
    sessionStore: SessionStore,
    okHttpClient: OkHttpClient,
    buildMeta: BuildMeta,
    dispatchers: CoroutineDispatchers,
    @SessionCoroutineScope sessionCoroutineScope: CoroutineScope,
) {
    internal val serverName: String? = matrixClient.userIdServerName()

    internal val discoveredBridges = DiscoveredBridges()

    internal val manualBridges = ManualBridges(
        file = SmallJsonFile(File(matrixClient.sessionPaths.fileDirectory, MANUAL_BRIDGES_FILE_NAME), ManualBridgesFileDto.serializer(), dispatchers.io),
        discovered = discoveredBridges,
        serverName = serverName,
    )

    internal val leftRooms = LeftRoomMemory(
        file = SmallJsonFile(
            File(matrixClient.sessionPaths.fileDirectory, LEFT_ROOMS_FILE_NAME),
            LeftRoomsFileDto.serializer(),
            dispatchers.io,
            maxBytes = LEFT_ROOMS_MAX_FILE_BYTES,
        ),
    )

    /** One bridge HTTP client and one provisioning client per session, shared by the registry and the screens. */
    private val bridgeHttpClient = createBridgeHttpClient(okHttpClient)

    internal val provisioningClient = createProvisioningClient(
        matrixClient = matrixClient,
        sessionStore = sessionStore,
        bridgeHttpClient = bridgeHttpClient,
        allowCleartext = buildMeta.isDebuggable,
        discoveredBridges = discoveredBridges,
    )

    internal val registry: DefaultBridgeRegistry = createBridgeRegistry(
        matrixClient = matrixClient,
        sessionStore = sessionStore,
        appOkHttpClient = okHttpClient,
        buildMeta = buildMeta,
        dispatchers = dispatchers,
        coroutineScope = sessionCoroutineScope,
        discoveredBridges = discoveredBridges,
        leftRooms = leftRooms,
        manualBridgeUrls = manualBridges::urls,
        bridgeHttpClient = bridgeHttpClient,
        provisioningClient = provisioningClient,
    )

    /** The registry as its public interface, for [SessionBridgeRegistry]. */
    internal val publicRegistry: BridgeRegistry get() = registry

    /** M7: which network each room belongs to, for [SessionRoomOrigins]. */
    internal val roomOrigins: DefaultRoomOrigins = createRoomOrigins(
        matrixClient = matrixClient,
        sessionStore = sessionStore,
        bridgeHttpClient = bridgeHttpClient,
        buildMeta = buildMeta,
        dispatchers = dispatchers,
        coroutineScope = sessionCoroutineScope,
        registry = registry,
    )

    /** Login IDs to sign in again, in memory only. See [ReconnectKeys]. */
    private val reconnectKeys = ReconnectKeys()

    /** Keeps [loginId] in memory and gives a random key that stands for it in navigation state. */
    internal fun rememberReconnectLoginId(loginId: String): String = reconnectKeys.remember(loginId)

    /** The login ID behind a key from [rememberReconnectLoginId], or null when it is not known (for example after the app was restarted). */
    internal fun reconnectLoginId(key: String): String? = reconnectKeys.loginId(key)
}
