/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.sdk

import ca.gureet.stonechat.features.networks.api.BridgeRegistry
import ca.gureet.stonechat.features.networks.impl.client.AccessTokenProvider
import ca.gureet.stonechat.features.networks.impl.client.ProvisioningClient
import ca.gureet.stonechat.features.networks.impl.discovery.BridgeDiscovery
import ca.gureet.stonechat.features.networks.impl.http.deriveBridgeHttpClient
import ca.gureet.stonechat.features.networks.impl.http.deriveWaitHttpClient
import ca.gureet.stonechat.features.networks.impl.registry.BridgeRegistryStore
import ca.gureet.stonechat.features.networks.impl.registry.DefaultBridgeRegistry
import ca.gureet.stonechat.features.networks.impl.registry.HttpBridgeDirectory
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
 * Builds the registry for one session. Nothing calls this yet: M4 decides when the registry is created and
 * when [BridgeRegistry.refresh] runs. [coroutineScope] should be the session's scope.
 * Cleartext `http://` bridge URLs are accepted only when [BuildMeta.isDebuggable].
 */
fun createBridgeRegistry(
    matrixClient: MatrixClient,
    sessionStore: SessionStore,
    appOkHttpClient: OkHttpClient,
    buildMeta: BuildMeta,
    dispatchers: CoroutineDispatchers,
    coroutineScope: CoroutineScope,
): BridgeRegistry {
    val bridgeClient = createBridgeHttpClient(appOkHttpClient)
    return DefaultBridgeRegistry(
        directory = HttpBridgeDirectory(
            serverName = matrixClient.userIdServerName(),
            homeserverUrl = matrixClient.homeserverUrl,
            discovery = BridgeDiscovery(bridgeClient, allowCleartext = buildMeta.isDebuggable),
            client = createProvisioningClient(matrixClient, sessionStore, bridgeClient),
        ),
        gateway = SdkBridgeRoomGateway(matrixClient),
        store = BridgeRegistryStore(File(matrixClient.sessionPaths.cacheDirectory, REGISTRY_FILE_NAME), dispatchers.io),
        scope = coroutineScope,
    )
}

/** The bridge client for one session. M4's login screens use this. [bridgeHttpClient] comes from [createBridgeHttpClient]. */
internal fun createProvisioningClient(
    matrixClient: MatrixClient,
    sessionStore: SessionStore,
    bridgeHttpClient: OkHttpClient,
) = ProvisioningClient(
    userId = matrixClient.sessionId,
    tokens = SessionStoreAccessTokenProvider(sessionStore, matrixClient.sessionId),
    httpClient = bridgeHttpClient,
    waitHttpClient = deriveWaitHttpClient(bridgeHttpClient),
)
