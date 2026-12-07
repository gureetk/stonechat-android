/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import com.bumble.appyx.core.plugin.Plugin
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedInject
import io.element.android.annotations.ContributesNode
import io.element.android.libraries.architecture.NodeInputs
import io.element.android.libraries.architecture.inputs
import io.element.android.libraries.di.SessionScope

@ContributesNode(SessionScope::class)
@AssistedInject
class NetworkLoginNode(
    @Assisted buildContext: BuildContext,
    @Assisted plugins: List<Plugin>,
    presenterFactory: NetworkLoginPresenter.Factory,
) : Node(buildContext, plugins = plugins) {
    /**
     * [existingLoginId] is resolved by the flow node from an in-memory key, so that it is never put in saved state.
     * [reconnectLost] is true when that key no longer resolves (the app was stopped): see [LoginScreenStep.ReconnectLost].
     */
    data class Inputs(val bridgeUrl: String, val existingLoginId: String?, val reconnectLost: Boolean = false) : NodeInputs {
        // A login ID can be a phone number: keep it out of logs.
        override fun toString() = "Inputs(existingLoginId=${if (existingLoginId == null) "null" else "<redacted>"}, reconnectLost=$reconnectLost)"
    }

    private val inputs: Inputs = inputs()
    private val presenter = presenterFactory.create(inputs.bridgeUrl, inputs.existingLoginId, inputs.reconnectLost)

    @Composable
    override fun View(modifier: Modifier) {
        val state = presenter.present()
        NetworkLoginView(
            state = state,
            onBackClick = ::navigateUp,
            onDone = ::navigateUp,
            modifier = modifier,
        )
    }
}
