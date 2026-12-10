/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.push.impl

import ca.gureet.stonechat.pushproviders.unifiedpush.StonechatOwnGatewayPolicy
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.pushstore.api.clientsecret.PushClientSecret
import kotlinx.coroutines.flow.first

/** M14: "Never use the public gateway" for the session that owns a UnifiedPush instance. An unknown instance is not refused. */
@ContributesBinding(AppScope::class)
class DefaultStonechatOwnGatewayPolicy(
    private val pushClientSecret: PushClientSecret,
    private val pushSetupStore: PushSetupStore,
) : StonechatOwnGatewayPolicy {
    override suspend fun onlyOwnGateway(clientSecret: String): Boolean {
        val sessionId = pushClientSecret.getUserIdFromSecret(clientSecret) ?: return false
        return pushSetupStore.onlyOwnGateway(sessionId).first()
    }
}
