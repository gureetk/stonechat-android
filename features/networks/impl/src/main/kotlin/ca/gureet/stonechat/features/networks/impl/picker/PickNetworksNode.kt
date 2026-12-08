/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.picker

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import com.bumble.appyx.core.plugin.Plugin
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedInject
import io.element.android.annotations.ContributesNode
import io.element.android.libraries.architecture.callback
import io.element.android.libraries.di.SessionScope

@ContributesNode(SessionScope::class)
@AssistedInject
class PickNetworksNode(
    @Assisted buildContext: BuildContext,
    @Assisted plugins: List<Plugin>,
    private val presenter: PickNetworksPresenter,
) : Node(buildContext, plugins = plugins) {
    interface Callback : Plugin {
        fun openLogin(bridgeUrl: String, existingLoginId: String?)

        /** Skip for now, or Done. */
        fun onDone()
    }

    private val callback: Callback = callback()

    @Composable
    override fun View(modifier: Modifier) {
        val state = presenter.present()
        PickNetworksView(
            state = state,
            onTileClick = { tile -> callback.openLogin(tile.bridgeUrl, tile.reconnectLoginId) },
            onDone = callback::onDone,
            modifier = modifier,
        )
    }
}
