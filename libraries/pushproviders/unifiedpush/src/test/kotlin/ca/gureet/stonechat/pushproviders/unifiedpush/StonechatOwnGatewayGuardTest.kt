/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.pushproviders.unifiedpush

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.pushproviders.unifiedpush.FakeDefaultPushGatewayHttpUrlProvider
import io.element.android.libraries.pushproviders.unifiedpush.FakeUnifiedPushStore
import io.element.android.libraries.pushproviders.unifiedpush.UnifiedPushGatewayResolverResult
import kotlinx.coroutines.test.runTest
import org.junit.Test

private const val SECRET = "aSecret"
private const val PUBLIC_GATEWAY = "https://matrix.gateway.unifiedpush.org/_matrix/push/v1/notify"
private const val OWN_GATEWAY = "https://ntfy.example.org/_matrix/push/v1/notify"

class StonechatOwnGatewayGuardTest {
    private fun guard(onlyOwn: Boolean, earlierGateway: String? = null) = StonechatOwnGatewayGuard(
        policy = { onlyOwn },
        unifiedPushStore = FakeUnifiedPushStore(getPushGatewayResult = { earlierGateway }),
        defaultPushGatewayHttpUrlProvider = FakeDefaultPushGatewayHttpUrlProvider { PUBLIC_GATEWAY },
    )

    @Test
    fun `the endpoint's own gateway is never refused`() = runTest {
        assertThat(guard(onlyOwn = true).refusal(UnifiedPushGatewayResolverResult.Success(OWN_GATEWAY), SECRET)).isNull()
        assertThat(guard(onlyOwn = false).refusal(UnifiedPushGatewayResolverResult.Success(OWN_GATEWAY), SECRET)).isNull()
    }

    @Test
    fun `no Matrix gateway with the switch off falls back as Element does`() = runTest {
        assertThat(guard(onlyOwn = false).refusal(UnifiedPushGatewayResolverResult.NoMatrixGateway, SECRET)).isNull()
    }

    @Test
    fun `no Matrix gateway with the switch on is refused`() = runTest {
        assertThat(guard(onlyOwn = true).refusal(UnifiedPushGatewayResolverResult.NoMatrixGateway, SECRET))
            .isInstanceOf(NoOwnGatewayException::class.java)
    }

    @Test
    fun `an invalid endpoint URL with the switch on is refused, and with it off falls back`() = runTest {
        assertThat(guard(onlyOwn = true).refusal(UnifiedPushGatewayResolverResult.ErrorInvalidUrl, SECRET))
            .isInstanceOf(NoOwnGatewayException::class.java)
        assertThat(guard(onlyOwn = false).refusal(UnifiedPushGatewayResolverResult.ErrorInvalidUrl, SECRET)).isNull()
    }

    @Test
    fun `an unreachable push server with an earlier own gateway keeps it`() = runTest {
        assertThat(guard(onlyOwn = true, earlierGateway = OWN_GATEWAY).refusal(UnifiedPushGatewayResolverResult.Error(OWN_GATEWAY), SECRET)).isNull()
    }

    @Test
    fun `an unreachable push server with no earlier gateway, or only the public one, is refused when the switch is on`() = runTest {
        assertThat(guard(onlyOwn = true, earlierGateway = null).refusal(UnifiedPushGatewayResolverResult.Error(OWN_GATEWAY), SECRET))
            .isInstanceOf(OwnGatewayUnreachableException::class.java)
        assertThat(guard(onlyOwn = true, earlierGateway = PUBLIC_GATEWAY).refusal(UnifiedPushGatewayResolverResult.Error(OWN_GATEWAY), SECRET))
            .isInstanceOf(OwnGatewayUnreachableException::class.java)
        assertThat(guard(onlyOwn = false, earlierGateway = null).refusal(UnifiedPushGatewayResolverResult.Error(OWN_GATEWAY), SECRET)).isNull()
    }

    @Test
    fun `the host is all that is kept of an endpoint`() {
        assertThat(StonechatEndpointHost.of("https://ntfy.example.org/upAbCdEf123?up=1")).isEqualTo("ntfy.example.org")
        assertThat(StonechatEndpointHost.of("https://ntfy.example.org:8443/upAbCdEf123")).isEqualTo("ntfy.example.org")
        assertThat(StonechatEndpointHost.of("not a url")).isEqualTo(StonechatEndpointHost.UNKNOWN)
        assertThat(StonechatEndpointHost.of("")).isEqualTo(StonechatEndpointHost.UNKNOWN)
    }

    @Test
    fun `the refusals carry no URL`() {
        assertThat(NoOwnGatewayException().message).doesNotContain("http")
        assertThat(OwnGatewayUnreachableException().message).doesNotContain("http")
    }
}
