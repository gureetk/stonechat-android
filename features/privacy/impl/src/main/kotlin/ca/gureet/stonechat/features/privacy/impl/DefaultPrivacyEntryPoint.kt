/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.privacy.impl

import ca.gureet.stonechat.features.privacy.api.PrivacyEntryPoint
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.architecture.createNode
import io.element.android.libraries.di.SessionScope

@ContributesBinding(SessionScope::class)
class DefaultPrivacyEntryPoint : PrivacyEntryPoint {
    override fun createNode(
        parentNode: Node,
        buildContext: BuildContext,
        params: PrivacyEntryPoint.Params,
        callback: PrivacyEntryPoint.Callback,
    ): Node {
        return parentNode.createNode<PrivacyFlowNode>(buildContext, plugins = listOf(params, callback))
    }
}
