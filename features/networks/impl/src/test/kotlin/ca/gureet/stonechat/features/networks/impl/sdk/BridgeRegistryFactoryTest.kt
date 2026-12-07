/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.sdk

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.test.A_USER_ID
import io.element.android.libraries.network.di.NetworkBindingContainer
import io.element.android.libraries.network.interceptors.DynamicHttpLoggingInterceptor
import io.element.android.libraries.network.interceptors.UserAgentInterceptor
import io.element.android.libraries.network.useragent.SimpleUserAgentProvider
import io.element.android.libraries.preferences.test.InMemoryAppPreferencesStore
import io.element.android.libraries.sessionstorage.test.InMemorySessionStore
import io.element.android.libraries.sessionstorage.test.aSessionData
import kotlinx.coroutines.test.runTest
import okhttp3.logging.HttpLoggingInterceptor
import org.junit.Test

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
}
