/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.test

import ca.gureet.stonechat.features.networks.api.NetworksEntryPoint
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import io.element.android.tests.testutils.lambda.lambdaError

class FakeNetworksEntryPoint : NetworksEntryPoint {
    override fun createNode(parentNode: Node, buildContext: BuildContext): Node = lambdaError()

    override fun createFirstRunNode(
        parentNode: Node,
        buildContext: BuildContext,
        callback: NetworksEntryPoint.FirstRunCallback,
    ): Node = lambdaError()
}
