/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.api

import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import io.element.android.features.home.api.HomeEntryPoint
import io.element.android.libraries.architecture.FeatureEntryPoint

/**
 * Stonechat's inbox, which takes the place of Element's home screen after sign-in.
 *
 * It has the same shape as [HomeEntryPoint.createNode] and takes the same [HomeEntryPoint.Callback], so the logged-in
 * flow swaps one injected type and keeps its callback object.
 */
interface InboxEntryPoint : FeatureEntryPoint {
    fun createNode(
        parentNode: Node,
        buildContext: BuildContext,
        callback: HomeEntryPoint.Callback,
    ): Node
}
