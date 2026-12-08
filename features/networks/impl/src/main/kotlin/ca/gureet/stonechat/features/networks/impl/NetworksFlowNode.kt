/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl

import android.os.Parcelable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ca.gureet.stonechat.features.networks.api.NetworksEntryPoint
import ca.gureet.stonechat.features.networks.impl.di.NetworksSession
import ca.gureet.stonechat.features.networks.impl.list.NetworksListNode
import ca.gureet.stonechat.features.networks.impl.login.NetworkLoginNode
import ca.gureet.stonechat.features.networks.impl.picker.PickNetworksNode
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import com.bumble.appyx.core.plugin.Plugin
import com.bumble.appyx.navmodel.backstack.BackStack
import com.bumble.appyx.navmodel.backstack.activeElement
import com.bumble.appyx.navmodel.backstack.operation.push
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedInject
import io.element.android.annotations.ContributesNode
import io.element.android.libraries.architecture.BackstackView
import io.element.android.libraries.architecture.BaseFlowNode
import io.element.android.libraries.architecture.createNode
import io.element.android.libraries.di.SessionScope
import kotlinx.parcelize.Parcelize

/** Networks: the list, and a login for one network. */
@ContributesNode(SessionScope::class)
@AssistedInject
class NetworksFlowNode(
    @Assisted buildContext: BuildContext,
    @Assisted plugins: List<Plugin>,
    private val session: NetworksSession,
) : BaseFlowNode<NetworksFlowNode.NavTarget>(
    backstack = BackStack(
        // M9: opened as "Choose your networks" when the caller gave a first-run callback, else as the Networks list.
        initialElement = if (plugins.any { it is NetworksEntryPoint.FirstRunCallback }) NavTarget.Picker else NavTarget.Root,
        savedStateMap = buildContext.savedStateMap,
    ),
    buildContext = buildContext,
    plugins = plugins,
) {
    private val firstRunCallback: NetworksEntryPoint.FirstRunCallback? = plugins.filterIsInstance<NetworksEntryPoint.FirstRunCallback>().firstOrNull()

    sealed interface NavTarget : Parcelable {
        @Parcelize
        data object Root : NavTarget

        /** M9: "Choose your networks", the grid of first run. */
        @Parcelize
        data object Picker : NavTarget

        /**
         * [reconnectKey] stands for the login ID of a login to sign in again. Login IDs can be phone numbers, so they
         * are kept in memory ([NetworksSession.reconnectLoginId]) and never written to saved state.
         */
        @Parcelize
        data class Login(val bridgeUrl: String, val reconnectKey: String?) : NavTarget {
            // Element's navigation logs targets when they are popped. Bridge addresses stay out of logs.
            override fun toString() = "Login(reconnect=${reconnectKey != null})"
        }
    }

    private fun openLogin(bridgeUrl: String, existingLoginId: String?) {
        // A quick second tap on Connect must not stack a second login screen.
        if (backstack.elements.value.activeElement is NavTarget.Login) return
        backstack.push(NavTarget.Login(bridgeUrl, existingLoginId?.let(session::rememberReconnectLoginId)))
    }

    override fun resolve(navTarget: NavTarget, buildContext: BuildContext): Node {
        return when (navTarget) {
            NavTarget.Root -> {
                val callback = object : NetworksListNode.Callback {
                    override fun openLogin(bridgeUrl: String, existingLoginId: String?) = this@NetworksFlowNode.openLogin(bridgeUrl, existingLoginId)
                }
                createNode<NetworksListNode>(buildContext, plugins = listOf(callback))
            }
            NavTarget.Picker -> {
                val callback = object : PickNetworksNode.Callback {
                    override fun openLogin(bridgeUrl: String, existingLoginId: String?) = this@NetworksFlowNode.openLogin(bridgeUrl, existingLoginId)

                    override fun onDone() {
                        firstRunCallback?.onDone()
                    }
                }
                createNode<PickNetworksNode>(buildContext, plugins = listOf(callback))
            }
            is NavTarget.Login -> {
                val inputs = navTarget.toInputs(session::reconnectLoginId)
                createNode<NetworkLoginNode>(buildContext, plugins = listOf(inputs))
            }
        }
    }

    @Composable
    override fun View(modifier: Modifier) {
        BackstackView()
    }
}

/**
 * The login screen's inputs for this target. [reconnectLoginId] gives the login ID a reconnect key stands for, or null
 * when it is not known: then the screen was restored after the app was stopped, and the login was in memory only.
 */
internal fun NetworksFlowNode.NavTarget.Login.toInputs(reconnectLoginId: (String) -> String?): NetworkLoginNode.Inputs {
    val existingLoginId = reconnectKey?.let(reconnectLoginId)
    return NetworkLoginNode.Inputs(
        bridgeUrl = bridgeUrl,
        existingLoginId = existingLoginId,
        reconnectLost = reconnectKey != null && existingLoginId == null,
    )
}
