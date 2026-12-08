/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.sdk

import ca.gureet.stonechat.features.networks.impl.client.AccessTokenProvider
import ca.gureet.stonechat.features.networks.impl.client.ProvisioningClient
import ca.gureet.stonechat.features.networks.impl.discovery.BridgeDiscovery
import ca.gureet.stonechat.features.networks.impl.discovery.DiscoveredBridges
import ca.gureet.stonechat.features.networks.impl.http.deriveBridgeHttpClient
import ca.gureet.stonechat.features.networks.impl.http.deriveWaitHttpClient
import ca.gureet.stonechat.features.networks.api.BridgeRegistry
import ca.gureet.stonechat.features.networks.impl.origin.DefaultRoomOrigins
import ca.gureet.stonechat.features.networks.impl.origin.HomeserverStateClient
import ca.gureet.stonechat.features.networks.impl.origin.MANUAL_TAGS_FILE_NAME
import ca.gureet.stonechat.features.networks.impl.origin.MANUAL_TAGS_MAX_FILE_BYTES
import ca.gureet.stonechat.features.networks.impl.origin.ManualTagStore
import ca.gureet.stonechat.features.networks.impl.origin.ManualTagsFileDto
import ca.gureet.stonechat.features.networks.impl.origin.ORIGINS_FILE_NAME
import ca.gureet.stonechat.features.networks.impl.origin.ORIGINS_MAX_FILE_BYTES
import ca.gureet.stonechat.features.networks.impl.origin.OriginStore
import ca.gureet.stonechat.features.networks.impl.origin.OriginsFileDto
import ca.gureet.stonechat.features.networks.impl.persist.SmallJsonFile
import ca.gureet.stonechat.features.networks.impl.registry.BridgeRegistryStore
import ca.gureet.stonechat.features.networks.impl.registry.DefaultBridgeRegistry
import ca.gureet.stonechat.features.networks.impl.registry.HttpBridgeDirectory
import ca.gureet.stonechat.features.networks.impl.registry.LeftRoomMemory
import ca.gureet.stonechat.features.networks.impl.registry.REGISTRY_FILE_NAME
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.core.meta.BuildMeta
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.network.interceptors.UserAgentInterceptor
import io.element.android.libraries.sessionstorage.api.SessionStore
import kotlinx.coroutines.CoroutineScope
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.io.File

/** Reads the session's access token from [SessionStore] for every call, because it can rotate. */
internal class SessionStoreAccessTokenProvider(
    private val sessionStore: SessionStore,
    private val sessionId: SessionId,
) : AccessTokenProvider {
    override suspend fun accessToken(): String? = sessionStore.getSession(sessionId.value)?.accessToken
}

/** Only the user-agent interceptor survives in the bridge client. Everything else, the logging interceptor first, is removed. */
internal fun keepForBridgeCalls(interceptor: Interceptor): Boolean = interceptor is UserAgentInterceptor

/** The bridge client derived from the app's shared client. See [deriveBridgeHttpClient]. */
internal fun createBridgeHttpClient(appOkHttpClient: OkHttpClient): OkHttpClient =
    deriveBridgeHttpClient(appOkHttpClient, ::keepForBridgeCalls)

/**
 * Builds the registry for one session. [ca.gureet.stonechat.features.networks.impl.di.NetworksSession] calls it once
 * per session. [coroutineScope] should be the session's
 * scope; the registry's own work runs on [CoroutineDispatchers.io].
 * Cleartext `http://` bridge URLs are accepted only when [BuildMeta.isDebuggable].
 * [discoveredBridges] must be the session's one instance, also given to [createProvisioningClient].
 * Create one registry per session: bind it with `@SingleIn(SessionScope::class)` as well as `@ContributesBinding`,
 * because each registry reads the space filters for as long as [coroutineScope] lives.
 */
internal fun createBridgeRegistry(
    matrixClient: MatrixClient,
    sessionStore: SessionStore,
    appOkHttpClient: OkHttpClient,
    buildMeta: BuildMeta,
    dispatchers: CoroutineDispatchers,
    coroutineScope: CoroutineScope,
    discoveredBridges: DiscoveredBridges,
    leftRooms: LeftRoomMemory? = null,
    manualBridgeUrls: suspend () -> List<String> = { emptyList() },
    /** The session's bridge client, from [createBridgeHttpClient]. Made here when not given. */
    bridgeHttpClient: OkHttpClient = createBridgeHttpClient(appOkHttpClient),
    /**
     * The session's provisioning client, so that the registry and the screens share one, with one memory of each
     * bridge's API version. Made here when not given.
     */
    provisioningClient: ProvisioningClient? = null,
): DefaultBridgeRegistry {
    val bridgeClient = bridgeHttpClient
    val allowCleartext = buildMeta.isDebuggable
    return DefaultBridgeRegistry(
        directory = HttpBridgeDirectory(
            serverName = matrixClient.userIdServerName(),
            homeserverUrl = matrixClient.homeserverUrl,
            discovery = BridgeDiscovery(bridgeClient, allowCleartext = allowCleartext, discovered = discoveredBridges),
            client = provisioningClient ?: createProvisioningClient(matrixClient, sessionStore, bridgeClient, allowCleartext, discoveredBridges),
            manualBridges = manualBridgeUrls,
        ),
        gateway = SdkBridgeRoomGateway(matrixClient),
        store = BridgeRegistryStore(File(matrixClient.sessionPaths.cacheDirectory, REGISTRY_FILE_NAME), dispatchers.io, allowCleartext),
        scope = coroutineScope,
        workContext = dispatchers.io,
        leftRooms = leftRooms,
    )
}

/**
 * The bridge client for one session. M4's login screens use this. [bridgeHttpClient] comes from [createBridgeHttpClient].
 * It only calls bridges that the session's discovery has listed in this run (see [DiscoveredBridges]).
 */
internal fun createProvisioningClient(
    matrixClient: MatrixClient,
    sessionStore: SessionStore,
    bridgeHttpClient: OkHttpClient,
    allowCleartext: Boolean,
    discoveredBridges: DiscoveredBridges,
) = ProvisioningClient(
    userId = matrixClient.sessionId,
    tokens = SessionStoreAccessTokenProvider(sessionStore, matrixClient.sessionId),
    httpClient = bridgeHttpClient,
    waitHttpClient = deriveWaitHttpClient(bridgeHttpClient),
    allowCleartext = allowCleartext,
    isDiscovered = discoveredBridges::contains,
)

/**
 * M7: the bridge info reader of [createRoomOrigins]: the session's own homeserver, the session's token read for each
 * call, the bridge client (no logging interceptor, no redirects), cleartext only in debuggable builds.
 */
internal fun createHomeserverStateClient(
    matrixClient: MatrixClient,
    sessionStore: SessionStore,
    bridgeHttpClient: OkHttpClient,
    buildMeta: BuildMeta,
) = HomeserverStateClient(
    homeserverUrl = matrixClient.homeserverUrl,
    tokens = SessionStoreAccessTokenProvider(sessionStore, matrixClient.sessionId),
    httpClient = bridgeHttpClient,
    allowCleartext = buildMeta.isDebuggable,
)

/**
 * M7: the session's [DefaultRoomOrigins]. Bridge info is read from the session's own homeserver with the session's bridge
 * HTTP client (no logging interceptor, no redirects), the token read for each call. Detected origins are a cache (cache
 * directory); manual tags are the user's data (files directory).
 */
internal fun createRoomOrigins(
    matrixClient: MatrixClient,
    sessionStore: SessionStore,
    bridgeHttpClient: OkHttpClient,
    buildMeta: BuildMeta,
    dispatchers: CoroutineDispatchers,
    coroutineScope: CoroutineScope,
    registry: BridgeRegistry,
) = DefaultRoomOrigins(
    registry = registry,
    gateway = SdkBridgeRoomGateway(matrixClient),
    reader = createHomeserverStateClient(matrixClient, sessionStore, bridgeHttpClient, buildMeta),
    store = OriginStore(
        SmallJsonFile(File(matrixClient.sessionPaths.cacheDirectory, ORIGINS_FILE_NAME), OriginsFileDto.serializer(), dispatchers.io, ORIGINS_MAX_FILE_BYTES),
        saveScope = coroutineScope,
        saveContext = dispatchers.io,
    ),
    manual = ManualTagStore(
        SmallJsonFile(
            File(matrixClient.sessionPaths.fileDirectory, MANUAL_TAGS_FILE_NAME),
            ManualTagsFileDto.serializer(),
            dispatchers.io,
            MANUAL_TAGS_MAX_FILE_BYTES,
        ),
    ),
    ownServerName = matrixClient.userIdServerName(),
    scope = coroutineScope,
    workContext = dispatchers.io,
)
