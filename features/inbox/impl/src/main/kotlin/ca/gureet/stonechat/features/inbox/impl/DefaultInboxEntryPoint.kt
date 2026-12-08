/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl

import ca.gureet.stonechat.features.inbox.api.InboxEntryPoint
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.ContributesBinding
import io.element.android.features.home.api.HomeEntryPoint
import io.element.android.libraries.architecture.createNode

@ContributesBinding(AppScope::class)
class DefaultInboxEntryPoint : InboxEntryPoint {
    override fun createNode(
        parentNode: Node,
        buildContext: BuildContext,
        callback: HomeEntryPoint.Callback,
    ): Node {
        return parentNode.createNode<InboxFlowNode>(buildContext, listOf(callback))
    }
}
