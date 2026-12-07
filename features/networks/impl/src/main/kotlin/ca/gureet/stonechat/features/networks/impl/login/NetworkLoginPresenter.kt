/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import ca.gureet.stonechat.features.networks.api.NetworksSessionStarter
import ca.gureet.stonechat.features.networks.impl.client.DisplayType
import ca.gureet.stonechat.features.networks.impl.di.NetworksSession
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope

/**
 * Connects one network: picks a way to sign in, runs it with [LoginRunner], and shows each step.
 * Leaving the screen before the login completes ends the login process on the bridge.
 */
@AssistedInject
class NetworkLoginPresenter(
    @Assisted private val bridgeUrl: String,
    /** Log in again as this existing login (reconnect), or null for a new one. */
    @Assisted private val existingLoginId: String?,
    private val session: NetworksSession,
    private val starter: NetworksSessionStarter,
    @SessionCoroutineScope private val sessionCoroutineScope: CoroutineScope,
) : Presenter<NetworkLoginState> {
    @AssistedFactory
    interface Factory {
        fun create(bridgeUrl: String, existingLoginId: String?): NetworkLoginPresenter
    }

    @Composable
    override fun present(): NetworkLoginState {
        val scope = rememberCoroutineScope()
        val runner = remember { LoginRunner(session.provisioningClient, bridgeUrl, scope, sessionCoroutineScope) }
        DisposableEffect(runner) { onDispose { runner.abandon() } }

        val networks by session.registry.networks.collectAsState()
        val network = networks.firstOrNull { it.bridgeUrl == bridgeUrl }
        val flows = remember(network) {
            network?.loginFlows.orEmpty()
                .filter { it.isSupported }
                .map { LoginFlowItem(id = it.id, name = it.name.text, description = it.description?.text) }
                .toImmutableList()
        }
        val progress by runner.state.collectAsState()

        // With one way to sign in, start it straight away.
        LaunchedEffect(flows.size) {
            if (flows.size == 1 && runner.state.value == LoginProgress.Idle) {
                runner.start(flows.single().id, existingLoginId)
            }
        }
        LaunchedEffect(progress) {
            if (progress == LoginProgress.Completed) starter.requestRefresh()
        }

        fun handleEvent(event: NetworkLoginEvent) {
            when (event) {
                is NetworkLoginEvent.ChooseFlow -> {
                    if (flows.any { it.id == event.flowId }) runner.start(event.flowId, existingLoginId)
                }
                // Back to Idle, which shows the list of ways to sign in.
                NetworkLoginEvent.ChooseAnotherFlow -> runner.abandon()
                NetworkLoginEvent.Retry -> runner.retry()
            }
        }

        val step = when {
            flows.isEmpty() && progress !is LoginProgress.Completed -> LoginScreenStep.NoSupportedFlow
            else -> progress.toScreenStep(hasSeveralFlows = flows.size > 1)
        }
        return NetworkLoginState(
            networkName = network?.name.orEmpty(),
            flows = flows,
            step = step,
            eventSink = ::handleEvent,
        )
    }
}

internal fun LoginProgress.toScreenStep(hasSeveralFlows: Boolean): LoginScreenStep = when (this) {
    LoginProgress.Idle -> if (hasSeveralFlows) LoginScreenStep.ChooseFlow else LoginScreenStep.Starting
    LoginProgress.Starting -> LoginScreenStep.Starting
    is LoginProgress.Waiting -> {
        val instructions = step.instructions?.text
        val data = step.data
        when {
            data.isNullOrEmpty() -> LoginScreenStep.Waiting(instructions)
            step.displayType == DisplayType.QR -> LoginScreenStep.ShowQrCode(data, instructions)
            step.displayType == DisplayType.CODE || step.displayType == DisplayType.EMOJI -> LoginScreenStep.ShowCode(data, instructions)
            // `nothing`, or a display type this version does not know: never show unknown data as a code.
            else -> LoginScreenStep.Waiting(instructions)
        }
    }
    is LoginProgress.StepNotSupported -> LoginScreenStep.StepNotSupported
    LoginProgress.Completed -> LoginScreenStep.Connected
    is LoginProgress.Failed -> when (val failure = reason) {
        LoginFailure.CannotReach -> LoginScreenStep.Failed(LoginFailureReason.CANNOT_REACH)
        LoginFailure.SignInRefused -> LoginScreenStep.Failed(LoginFailureReason.SIGN_IN_REFUSED)
        LoginFailure.NotAllowed -> LoginScreenStep.Failed(LoginFailureReason.NOT_ALLOWED)
        LoginFailure.Expired -> LoginScreenStep.Failed(LoginFailureReason.EXPIRED)
        LoginFailure.NotSupported -> LoginScreenStep.Failed(LoginFailureReason.NOT_SUPPORTED)
        is LoginFailure.Bridge -> LoginScreenStep.Failed(LoginFailureReason.BRIDGE_ERROR, failure.message)
        LoginFailure.Unknown -> LoginScreenStep.Failed(LoginFailureReason.UNKNOWN)
    }
}
