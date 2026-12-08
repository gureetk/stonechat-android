/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.test

import ca.gureet.stonechat.features.inbox.api.InboxEntryPoint
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import io.element.android.features.home.api.HomeEntryPoint
import io.element.android.tests.testutils.lambda.lambdaError

class FakeInboxEntryPoint : InboxEntryPoint {
    override fun createNode(
        parentNode: Node,
        buildContext: BuildContext,
        callback: HomeEntryPoint.Callback,
    ): Node = lambdaError()
}
