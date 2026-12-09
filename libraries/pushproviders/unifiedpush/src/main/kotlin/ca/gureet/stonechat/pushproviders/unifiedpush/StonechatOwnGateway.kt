/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.pushproviders.unifiedpush

import dev.zacsweers.metro.Inject
import io.element.android.libraries.pushproviders.unifiedpush.DefaultPushGatewayHttpUrlProvider
import io.element.android.libraries.pushproviders.unifiedpush.UnifiedPushGatewayResolverResult
import io.element.android.libraries.pushproviders.unifiedpush.UnifiedPushStore
import java.net.URI

/**
 * M14: the value of "Only use my own push server" for the session that owns a UnifiedPush instance (its client secret).
 * Implemented by Stonechat's push module, so this provider module does not depend on a feature.
 */
fun interface StonechatOwnGatewayPolicy {
    suspend fun onlyOwnGateway(clientSecret: String): Boolean
}

/** M14: the push server has no Matrix gateway and the user refused the public one. Carries no URL. */
class NoOwnGatewayException : Exception("The push server has no Matrix gateway and the public gateway is refused")

/** M14: the push server could not be asked for its gateway, no own gateway is stored, and the user refused the public one. */
class OwnGatewayUnreachableException : Exception("The push server could not be reached and the public gateway is refused")

/**
 * M14: decides, after Element's gateway resolver has answered for a new endpoint, whether the registration must stop because
 * it would otherwise fall back to the public gateway while "Only use my own push server" is on.
 *
 * Element's [io.element.android.libraries.pushproviders.unifiedpush.UnifiedPushGatewayUrlResolver] falls back to the default
 * gateway for [UnifiedPushGatewayResolverResult.NoMatrixGateway] and [UnifiedPushGatewayResolverResult.ErrorInvalidUrl], and
 * for [UnifiedPushGatewayResolverResult.Error] when no earlier gateway is stored. Those are the cases refused here. An
 * [UnifiedPushGatewayResolverResult.Error] with an earlier gateway of the user's own server keeps that gateway, as Element does.
 */
@Inject
class StonechatOwnGatewayGuard(
    private val policy: StonechatOwnGatewayPolicy,
    private val unifiedPushStore: UnifiedPushStore,
    private val defaultPushGatewayHttpUrlProvider: DefaultPushGatewayHttpUrlProvider,
) {
    /** Returns the failure to report instead of registering, or null to go on as Element does. */
    suspend fun refusal(result: UnifiedPushGatewayResolverResult, clientSecret: String): Exception? {
        if (result is UnifiedPushGatewayResolverResult.Success) return null
        if (!policy.onlyOwnGateway(clientSecret)) return null
        return when (result) {
            is UnifiedPushGatewayResolverResult.Error -> {
                val earlier = unifiedPushStore.getPushGateway(clientSecret)
                val defaultHost = StonechatEndpointHost.of(defaultPushGatewayHttpUrlProvider.provide())
                if (earlier != null && StonechatEndpointHost.of(earlier) != defaultHost) null else OwnGatewayUnreachableException()
            }
            UnifiedPushGatewayResolverResult.ErrorInvalidUrl,
            UnifiedPushGatewayResolverResult.NoMatrixGateway -> NoOwnGatewayException()
            is UnifiedPushGatewayResolverResult.Success -> null
        }
    }
}

/**
 * M14: the host name of an endpoint or gateway URL, the only part of it Stonechat logs or shows. The endpoint's path holds the
 * topic, which is a secret (whoever knows it can send pushes to the phone).
 */
object StonechatEndpointHost {
    const val UNKNOWN = "(no host)"

    fun of(url: String): String {
        val host = try {
            URI(url).host
        } catch (_: Exception) {
            null
        }
        return host?.takeIf { it.isNotBlank() } ?: UNKNOWN
    }
}
