/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.push.api

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import io.element.android.libraries.architecture.FeatureEntryPoint

/** M14: the "Set up notifications" screen, and the Delivery card that tops Element's Notifications screen. */
interface PushEntryPoint : FeatureEntryPoint {
    fun createSetupNode(
        parentNode: Node,
        buildContext: BuildContext,
    ): Node

    /**
     * The Delivery card: the status, the gateway, "Send test notification", "Check again", "Set up" when not set up, and
     * the "Never use the public gateway" switch.
     */
    @Composable
    fun DeliveryCard(
        onSetUpClick: () -> Unit,
        modifier: Modifier,
    )
}
