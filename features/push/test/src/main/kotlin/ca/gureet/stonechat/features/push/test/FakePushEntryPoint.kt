/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.push.test

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ca.gureet.stonechat.features.push.api.PushEntryPoint
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import io.element.android.tests.testutils.lambda.lambdaError

class FakePushEntryPoint : PushEntryPoint {
    override fun createSetupNode(parentNode: Node, buildContext: BuildContext): Node = lambdaError()

    @Composable
    override fun DeliveryCard(onSetUpClick: () -> Unit, modifier: Modifier) = Unit
}
