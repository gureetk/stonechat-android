/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.sdk

import ca.gureet.stonechat.features.networks.impl.client.BridgeError
import ca.gureet.stonechat.features.networks.impl.client.BridgeResult
import ca.gureet.stonechat.features.networks.impl.discovery.DiscoveredBridges
import ca.gureet.stonechat.features.networks.impl.discovery.DiscoveryResult
import ca.gureet.stonechat.features.networks.impl.origin.StateAnswer
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.test.A_SESSION_ID
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.test.A_USER_ID
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.core.aBuildMeta
import io.element.android.libraries.network.di.NetworkBindingContainer
import io.element.android.libraries.network.interceptors.DynamicHttpLoggingInterceptor
import io.element.android.libraries.network.interceptors.UserAgentInterceptor
import io.element.android.libraries.network.useragent.SimpleUserAgentProvider
import io.element.android.libraries.preferences.test.InMemoryAppPreferencesStore
import io.element.android.libraries.sessionstorage.test.InMemorySessionStore
import io.element.android.libraries.sessionstorage.test.aSessionData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Test
import java.util.concurrent.TimeUnit

class BridgeRegistryFactoryTest {
    @Test
    fun `the bridge client has no logging interceptor, and keeps the user agent`() {
        val appClient = NetworkBindingContainer.providesOkHttpClient(
            userAgentInterceptor = UserAgentInterceptor(SimpleUserAgentProvider("Stonechat test")),
            dynamicHttpLoggingInterceptor = DynamicHttpLoggingInterceptor(InMemoryAppPreferencesStore(), HttpLoggingInterceptor()),
        )
        // The app's client does have it: this is what the bridge client must not inherit.
        assertThat(appClient.interceptors.any { it is DynamicHttpLoggingInterceptor }).isTrue()

        val bridgeClient = createBridgeHttpClient(appClient)
        assertThat(bridgeClient.interceptors.none { it is DynamicHttpLoggingInterceptor || it is HttpLoggingInterceptor }).isTrue()
        assertThat(bridgeClient.networkInterceptors).isEmpty()
        assertThat(bridgeClient.interceptors).hasSize(1)
        assertThat(bridgeClient.interceptors.single()).isInstanceOf(UserAgentInterceptor::class.java)
    }

    @Test
    fun `the token is read from the session store on every call`() = runTest {
        val store = InMemorySessionStore(initialList = listOf(aSessionData(sessionId = A_USER_ID.value, accessToken = "first")))
        val provider = SessionStoreAccessTokenProvider(store, A_USER_ID)
        assertThat(provider.accessToken()).isEqualTo("first")
        store.updateData(aSessionData(sessionId = A_USER_ID.value, accessToken = "rotated"))
        assertThat(provider.accessToken()).isEqualTo("rotated")
        store.removeSession(A_USER_ID.value)
        assertThat(provider.accessToken()).isNull()
    }

    @Test
    fun `a release build's client refuses a cleartext bridge, even a discovered one`() = runTest {
        val server = MockWebServer().apply { start() }
        try {
            val bridgeUrl = server.url("/bridge").toString().trimEnd('/')
            val discovered = DiscoveredBridges().apply { update(DiscoveryResult.Found(listOf(bridgeUrl))) }
            val store = InMemorySessionStore(initialList = listOf(aSessionData(sessionId = A_SESSION_ID.value, accessToken = "token")))
            val release = createProvisioningClient(
                matrixClient = FakeMatrixClient(),
                sessionStore = store,
                bridgeHttpClient = createBridgeHttpClient(OkHttpClient()),
                allowCleartext = aBuildMeta(isDebuggable = false).isDebuggable,
                discoveredBridges = discovered,
            )
            assertThat(release.whoami(bridgeUrl)).isEqualTo(BridgeResult.Failure(BridgeError.RefusedRequest))
            assertThat(server.requestCount).isEqualTo(0)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `the bridge info reader asks the session's homeserver with the session's token, and a release build refuses cleartext`() = runBlocking<Unit> {
        val server = MockWebServer().apply { start() }
        try {
            server.enqueue(MockResponse().setResponseCode(200).setBody("[]"))
            val store = InMemorySessionStore(initialList = listOf(aSessionData(sessionId = A_SESSION_ID.value, accessToken = "token")))
            val matrixClient = FakeMatrixClient(sessionId = A_SESSION_ID, homeserverUrl = server.url("/").toString())
            val room = RoomId("!room:example.org")
            fun reader(debuggable: Boolean) =
                createHomeserverStateClient(matrixClient, store, createBridgeHttpClient(OkHttpClient()), aBuildMeta(isDebuggable = debuggable))
            withContext(Dispatchers.IO) {
                assertThat(reader(debuggable = false).bridgeInfoEvents(room)).isEqualTo(StateAnswer.NotSent)
                assertThat(server.requestCount).isEqualTo(0)
                assertThat(reader(debuggable = true).bridgeInfoEvents(room)).isEqualTo(StateAnswer.Events(emptyList()))
            }
            val request = server.takeRequest(1, TimeUnit.SECONDS)!!
            assertThat(request.requestUrl!!.encodedPath).isEqualTo("/_matrix/client/v3/rooms/!room:example.org/state")
            assertThat(request.getHeader("Authorization")).isEqualTo("Bearer token")
        } finally {
            server.shutdown()
        }
    }
}
