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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import ca.gureet.stonechat.features.networks.api.NetworksSessionStarter
import ca.gureet.stonechat.features.networks.impl.client.DisplayType
import ca.gureet.stonechat.features.networks.impl.di.NetworksBackend
import ca.gureet.stonechat.features.networks.impl.di.NetworksSession
import ca.gureet.stonechat.features.networks.impl.di.SessionNetworksBackend
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope

/**
 * Connects one network: picks a way to sign in, runs it with [LoginRunner], and shows each step.
 * Leaving the screen before the login completes ends the login process on the bridge. See [LoginScreenPresenter].
 */
@AssistedInject
class NetworkLoginPresenter(
    @Assisted bridgeUrl: String,
    /** Log in again as this existing login (reconnect), or null for a new one. */
    @Assisted existingLoginId: String?,
    /** True when this screen was a "Sign in again" whose login ID was lost with the app's memory. */
    @Assisted reconnectLost: Boolean,
    session: NetworksSession,
    starter: NetworksSessionStarter,
    @SessionCoroutineScope sessionCoroutineScope: CoroutineScope,
) : Presenter<NetworkLoginState> {
    @AssistedFactory
    interface Factory {
        fun create(bridgeUrl: String, existingLoginId: String?, reconnectLost: Boolean): NetworkLoginPresenter
    }

    private val presenter = LoginScreenPresenter(
        bridgeUrl = bridgeUrl,
        existingLoginId = existingLoginId,
        reconnectLost = reconnectLost,
        backend = SessionNetworksBackend(session, starter),
        cleanupScope = sessionCoroutineScope,
    )

    @Composable
    override fun present(): NetworkLoginState = presenter.present()
}

/** Whether the bridge may be called yet. See [LoginScreenPresenter]. */
internal enum class BridgeCheck { READY, CHECKING, UNAVAILABLE }

/**
 * The login screen's logic, over [NetworksBackend].
 *
 * - The provisioning client calls only bridges that discovery listed in this run. When the screen comes up before
 *   that (opened at once after a cold start, or restored after the app was stopped), it runs a refresh first and
 *   shows "starting"; if the bridge is still not listed afterwards, it shows "can't reach" with Try again.
 * - With one way to sign in, that login starts by itself.
 * - "Connected" is kept in saved state (a boolean, no secret), so a screen that is recreated after a completed login
 *   shows "connected" again instead of starting a second login.
 * - "Sign in again" restored after the app was stopped shows [LoginScreenStep.ReconnectLost] and starts nothing.
 * - "No way to sign in" is shown only while no login runs: a refresh that empties the flows mid-login does not hide a
 *   QR code that is still valid.
 */
internal class LoginScreenPresenter(
    private val bridgeUrl: String,
    private val existingLoginId: String?,
    private val reconnectLost: Boolean,
    private val backend: NetworksBackend,
    /** Outlives the screen: ending a login on the bridge runs here. */
    private val cleanupScope: CoroutineScope,
    private val runnerFactory: (CoroutineScope) -> LoginRunner = { scope -> LoginRunner(backend.loginApi, bridgeUrl, scope, cleanupScope) },
) : Presenter<NetworkLoginState> {
    @Composable
    override fun present(): NetworkLoginState {
        val scope = rememberCoroutineScope()
        val runner = remember { runnerFactory(scope) }
        DisposableEffect(runner) { onDispose { runner.abandon() } }

        var completed by rememberSaveable { mutableStateOf(false) }
        var bridgeCheck by remember { mutableStateOf(if (backend.isListed(bridgeUrl)) BridgeCheck.READY else BridgeCheck.CHECKING) }
        var checkAttempt by remember { mutableIntStateOf(0) }

        val networks by backend.networks.collectAsState()
        val network = networks.firstOrNull { it.bridgeUrl == bridgeUrl }
        val flows = remember(network) {
            network?.loginFlows.orEmpty()
                .filter { it.isSupported }
                .map { LoginFlowItem(id = it.id, name = it.name.text, description = it.description?.text) }
                .toImmutableList()
        }
        val progress by runner.state.collectAsState()
        val canStart = !reconnectLost && !completed && bridgeCheck == BridgeCheck.READY

        LaunchedEffect(checkAttempt) {
            if (reconnectLost || completed || bridgeCheck == BridgeCheck.READY) return@LaunchedEffect
            bridgeCheck = BridgeCheck.CHECKING
            backend.refresh()
            bridgeCheck = if (backend.isListed(bridgeUrl)) BridgeCheck.READY else BridgeCheck.UNAVAILABLE
        }

        // With one way to sign in, start it straight away.
        val singleFlowId = flows.singleOrNull()?.id
        LaunchedEffect(singleFlowId, canStart) {
            if (singleFlowId != null && canStart && runner.state.value == LoginProgress.Idle) {
                runner.start(singleFlowId, existingLoginId)
            }
        }
        LaunchedEffect(progress) {
            if (progress == LoginProgress.Completed && !completed) {
                completed = true
                backend.requestRefresh()
            }
        }

        fun handleEvent(event: NetworkLoginEvent) {
            when (event) {
                is NetworkLoginEvent.ChooseFlow -> {
                    if (canStart && flows.any { it.id == event.flowId }) runner.start(event.flowId, existingLoginId)
                }
                // Back to Idle, which shows the list of ways to sign in.
                NetworkLoginEvent.ChooseAnotherFlow -> runner.abandon()
                NetworkLoginEvent.Retry -> if (bridgeCheck == BridgeCheck.UNAVAILABLE) checkAttempt++ else if (canStart) runner.retry()
            }
        }

        val step = when {
            reconnectLost -> LoginScreenStep.ReconnectLost
            completed -> LoginScreenStep.Connected
            bridgeCheck == BridgeCheck.CHECKING -> LoginScreenStep.Starting
            bridgeCheck == BridgeCheck.UNAVAILABLE -> LoginScreenStep.Failed(LoginFailureReason.CANNOT_REACH)
            flows.isEmpty() && progress == LoginProgress.Idle -> LoginScreenStep.NoSupportedFlow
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
