/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.pushproviders.unifiedpush

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.test.A_USER_ID
import io.element.android.libraries.matrix.test.FakeMatrixClientProvider
import io.element.android.libraries.pushproviders.unifiedpush.FakeUnifiedPushStore
import io.element.android.libraries.pushproviders.unifiedpush.FakeUnregisterUnifiedPushUseCase
import io.element.android.libraries.pushstore.test.userpushstore.clientsecret.FakePushClientSecret
import kotlinx.coroutines.test.runTest
import org.junit.Test

private const val SECRET = "aSecret"
private const val ENDPOINT = "https://ntfy.example.org/upTopic"
private const val PUBLIC_GATEWAY = "https://matrix.gateway.unifiedpush.org/_matrix/push/v1/notify"

class DefaultStonechatEarlierPusherRemoverTest {
    @Test
    fun `with nothing stored, the store is cleared and Element's unregister is not called`() = runTest {
        val stored = mutableListOf<Pair<String, String?>>()
        val remover = DefaultStonechatEarlierPusherRemover(
            unifiedPushStore = FakeUnifiedPushStore(
                getEndpointResult = { null },
                getPushGatewayResult = { PUBLIC_GATEWAY },
                storeUpEndpointResult = { _, value -> stored += "endpoint" to value },
                storePushGatewayResult = { _, value -> stored += "gateway" to value },
            ),
            pushClientSecret = FakePushClientSecret(),
            matrixClientProvider = FakeMatrixClientProvider(),
            unregisterUnifiedPushUseCase = FakeUnregisterUnifiedPushUseCase(),
        )
        assertThat(remover.remove(SECRET).isSuccess).isTrue()
        assertThat(stored).containsExactly("endpoint" to null, "gateway" to null)
    }

    @Test
    fun `a stored pusher is removed from the homeserver without unregistering from the distributor`() = runTest {
        val calls = mutableListOf<Pair<String, Boolean>>()
        val remover = DefaultStonechatEarlierPusherRemover(
            unifiedPushStore = FakeUnifiedPushStore(
                getEndpointResult = { ENDPOINT },
                getPushGatewayResult = { PUBLIC_GATEWAY },
            ),
            pushClientSecret = FakePushClientSecret(getUserIdFromSecretResult = { A_USER_ID }),
            matrixClientProvider = FakeMatrixClientProvider(),
            unregisterUnifiedPushUseCase = FakeUnregisterUnifiedPushUseCase(
                unregisterLambda = { _, clientSecret, unregisterUnifiedPush ->
                    calls += clientSecret to unregisterUnifiedPush
                    Result.success(Unit)
                },
            ),
        )
        assertThat(remover.remove(SECRET).isSuccess).isTrue()
        assertThat(calls).containsExactly(SECRET to false)
    }

    @Test
    fun `a failure to remove the pusher is returned`() = runTest {
        val remover = DefaultStonechatEarlierPusherRemover(
            unifiedPushStore = FakeUnifiedPushStore(
                getEndpointResult = { ENDPOINT },
                getPushGatewayResult = { PUBLIC_GATEWAY },
            ),
            pushClientSecret = FakePushClientSecret(getUserIdFromSecretResult = { A_USER_ID }),
            matrixClientProvider = FakeMatrixClientProvider(),
            unregisterUnifiedPushUseCase = FakeUnregisterUnifiedPushUseCase(
                unregisterLambda = { _, _, _ -> Result.failure(IllegalStateException("offline")) },
            ),
        )
        assertThat(remover.remove(SECRET).isFailure).isTrue()
    }

    @Test
    fun `an unknown session is a failure`() = runTest {
        val remover = DefaultStonechatEarlierPusherRemover(
            unifiedPushStore = FakeUnifiedPushStore(
                getEndpointResult = { ENDPOINT },
                getPushGatewayResult = { PUBLIC_GATEWAY },
            ),
            pushClientSecret = FakePushClientSecret(getUserIdFromSecretResult = { null }),
            matrixClientProvider = FakeMatrixClientProvider(),
            unregisterUnifiedPushUseCase = FakeUnregisterUnifiedPushUseCase(),
        )
        assertThat(remover.remove(SECRET).isFailure).isTrue()
    }
}
