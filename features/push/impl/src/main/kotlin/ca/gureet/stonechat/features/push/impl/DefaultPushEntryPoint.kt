/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.push.impl

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ca.gureet.stonechat.features.push.api.PushEntryPoint
import ca.gureet.stonechat.features.push.impl.setup.PushDeliveryCardView
import ca.gureet.stonechat.features.push.impl.setup.PushSetupNode
import ca.gureet.stonechat.features.push.impl.setup.PushSetupPresenter
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.architecture.createNode
import io.element.android.libraries.di.SessionScope

@ContributesBinding(SessionScope::class)
class DefaultPushEntryPoint(
    private val presenter: PushSetupPresenter,
) : PushEntryPoint {
    override fun createSetupNode(parentNode: Node, buildContext: BuildContext): Node {
        return parentNode.createNode<PushSetupNode>(buildContext)
    }

    @Composable
    override fun DeliveryCard(onSetUpClick: () -> Unit, modifier: Modifier) {
        val state = presenter.present()
        PushDeliveryCardView(state = state, onSetUpClick = onSetUpClick, modifier = modifier)
    }
}
