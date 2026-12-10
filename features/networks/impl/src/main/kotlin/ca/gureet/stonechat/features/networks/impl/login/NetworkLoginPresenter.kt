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
import ca.gureet.stonechat.features.networks.impl.client.LoginErrorKind
import ca.gureet.stonechat.features.networks.impl.di.NetworksBackend
import ca.gureet.stonechat.features.networks.impl.di.NetworksSession
import ca.gureet.stonechat.features.networks.impl.di.SessionNetworksBackend
import ca.gureet.stonechat.features.networks.impl.login.web.UrlPolicy
import ca.gureet.stonechat.features.networks.impl.login.web.WebFeatures
import ca.gureet.stonechat.features.networks.impl.login.web.WebLoginPage
import ca.gureet.stonechat.features.networks.impl.login.web.checkCookieStep
import ca.gureet.stonechat.features.networks.impl.login.web.readInstalledWebFeatures
import io.element.android.libraries.core.meta.BuildMeta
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
    buildMeta: BuildMeta,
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
        isDebug = buildMeta.isDebuggable,
        readWebFeatures = ::readInstalledWebFeatures,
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
 * - A choice or a retry is taken only while no login is starting or waiting, so a quick second tap cannot stop the
 *   login the first tap started.
 */
internal class LoginScreenPresenter(
    private val bridgeUrl: String,
    private val existingLoginId: String?,
    private val reconnectLost: Boolean,
    private val backend: NetworksBackend,
    /** Outlives the screen: ending a login on the bridge runs here. */
    private val cleanupScope: CoroutineScope,
    /** M15: debug builds allow the rig's `http` pages ([UrlPolicy]). */
    private val isDebug: Boolean = false,
    /** M15: what the installed web view can do, read once per screen. */
    private val readWebFeatures: () -> WebFeatures = { WebFeatures.ALL },
    private val runnerFactory: (CoroutineScope, WebFeatures) -> LoginRunner = { scope, features ->
        // The refresh after a completed login starts from the runner: the screen may be in the background by then.
        LoginRunner(
            api = backend.loginApi,
            bridgeUrl = bridgeUrl,
            scope = scope,
            cleanupScope = cleanupScope,
            onCompleted = backend::requestRefresh,
            webCheck = { checkCookieStep(it, features, isDebug) },
        )
    },
) : Presenter<NetworkLoginState> {
    @Composable
    override fun present(): NetworkLoginState {
        val scope = rememberCoroutineScope()
        val webFeatures = remember { readWebFeatures() }
        val runner = remember { runnerFactory(scope, webFeatures) }
        DisposableEffect(runner) { onDispose { runner.abandon() } }

        var completed by rememberSaveable { mutableStateOf(false) }
        // Ready only when the bridge is listed and its answer to `whoami` is known: discovery lists a bridge before the
        // refresh has asked it, and without its answer the screen would show "no way to sign in" for a moment.
        var bridgeCheck by remember {
            val known = backend.isListed(bridgeUrl) && backend.networks.value.any { it.bridgeUrl == bridgeUrl }
            mutableStateOf(if (known) BridgeCheck.READY else BridgeCheck.CHECKING)
        }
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
        // Keyed on Idle too: back to Idle (another way chosen) after the flows went down to one starts that one.
        val isIdle = progress == LoginProgress.Idle
        LaunchedEffect(singleFlowId, canStart, isIdle) {
            if (singleFlowId != null && canStart && runner.state.value == LoginProgress.Idle) {
                runner.start(singleFlowId, existingLoginId)
            }
        }
        LaunchedEffect(progress) {
            // Saved for a recreated screen. The refresh was already asked for by the runner.
            if (progress == LoginProgress.Completed) completed = true
        }

        fun handleEvent(event: NetworkLoginEvent) {
            when (event) {
                is NetworkLoginEvent.ChooseFlow -> {
                    if (canStart && runner.state.value == LoginProgress.Idle && flows.any { it.id == event.flowId }) {
                        runner.start(event.flowId, existingLoginId)
                    }
                }
                // Back to Idle, which shows the list of ways to sign in.
                NetworkLoginEvent.ChooseAnotherFlow -> runner.abandon()
                NetworkLoginEvent.Retry -> when {
                    bridgeCheck == BridgeCheck.UNAVAILABLE -> checkAttempt++
                    canStart && runner.state.value.mayStartAgain() -> runner.retry()
                }
                // M12: the runner takes each only while its form is shown and not being sent, so a double tap sends once.
                is NetworkLoginEvent.SubmitForm -> runner.submit(event.values)
                NetworkLoginEvent.GoBackOneStep -> runner.goBack()
                // M15: taken once per web step, like a form.
                is NetworkLoginEvent.FinishWeb -> runner.submitWeb(event.values.asMap())
            }
        }

        val step = when {
            reconnectLost -> LoginScreenStep.ReconnectLost
            completed -> LoginScreenStep.Connected
            bridgeCheck == BridgeCheck.CHECKING -> LoginScreenStep.Starting
            bridgeCheck == BridgeCheck.UNAVAILABLE -> LoginScreenStep.Failed(LoginFailureReason.CANNOT_REACH)
            flows.isEmpty() && progress == LoginProgress.Idle -> LoginScreenStep.NoSupportedFlow
            else -> progress.toScreenStep(hasSeveralFlows = flows.size > 1, isDebug = isDebug, webFeatures = webFeatures)
        }
        return NetworkLoginState(
            networkName = network?.name.orEmpty(),
            isReconnect = existingLoginId != null || reconnectLost,
            flows = flows,
            // Another way to sign in is offered only where the bridge can be asked.
            canChooseAnotherFlow = flows.size > 1 && bridgeCheck == BridgeCheck.READY,
            step = step,
            eventSink = ::handleEvent,
        )
    }
}

/**
 * Nothing is starting or waiting. Read from the runner, not from the last composition, so a second tap sees the first.
 * M15: a hidden web sign-in that is not sending may start again: its "Try again" after the page gave up.
 */
private fun LoginProgress.mayStartAgain() = this == LoginProgress.Idle || this is LoginProgress.Failed || this is LoginProgress.StepNotSupported ||
    this is LoginProgress.WebRefused || (this is LoginProgress.NeedsWeb && step.hidden && !submitting)

internal fun LoginProgress.toScreenStep(
    hasSeveralFlows: Boolean,
    isDebug: Boolean = false,
    webFeatures: WebFeatures = WebFeatures.ALL,
): LoginScreenStep = when (this) {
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
    is LoginProgress.NeedsInput -> step.toFormStep(prefill = prefill, submitting = submitting, restarted = restarted)
    is LoginProgress.NeedsWeb -> {
        // The runner refused steps whose URL the policy blocks, so the host is there; checked again all the same.
        when (val decision = UrlPolicy.check(step.url, isDebug)) {
            is UrlPolicy.Decision.Allowed -> LoginScreenStep.WebLogin(
                page = WebLoginPage(
                    key = "${step.loginId}/${step.stepId}/${step.txnId.orEmpty()}",
                    step = step,
                    host = decision.host,
                    isDebug = isDebug,
                    features = webFeatures,
                ),
                submitting = submitting,
                restartNote = restarted,
            )
            is UrlPolicy.Decision.Blocked -> LoginScreenStep.WebRefused(WebRefusalReason.URL_BLOCKED)
        }
    }
    is LoginProgress.WebRefused -> LoginScreenStep.WebRefused(reason)
    is LoginProgress.StepNotSupported -> LoginScreenStep.StepNotSupported(
        when (stepType) {
            "cookies" -> UnsupportedStepKind.COOKIES
            "webauthn" -> UnsupportedStepKind.WEBAUTHN
            "client_http" -> UnsupportedStepKind.CLIENT_HTTP
            else -> UnsupportedStepKind.UNKNOWN
        }
    )
    LoginProgress.Completed -> LoginScreenStep.Connected
    is LoginProgress.Failed -> when (val failure = reason) {
        LoginFailure.CannotReach -> LoginScreenStep.Failed(LoginFailureReason.CANNOT_REACH)
        LoginFailure.SignInRefused -> LoginScreenStep.Failed(LoginFailureReason.SIGN_IN_REFUSED)
        LoginFailure.NotAllowed -> LoginScreenStep.Failed(LoginFailureReason.NOT_ALLOWED)
        LoginFailure.Expired, LoginFailure.LoginLost -> LoginScreenStep.Failed(LoginFailureReason.EXPIRED)
        LoginFailure.NotSupported -> LoginScreenStep.Failed(LoginFailureReason.NOT_SUPPORTED)
        is LoginFailure.Bridge -> LoginScreenStep.Failed(failure.kind.toFailureReason(), failure.message)
        is LoginFailure.TooManyLogins -> LoginScreenStep.Failed(LoginFailureReason.TOO_MANY_LOGINS, failure.message)
        LoginFailure.AlreadyFinished -> LoginScreenStep.Failed(LoginFailureReason.ALREADY_FINISHED)
        LoginFailure.AnswerLost -> LoginScreenStep.Failed(LoginFailureReason.ANSWER_LOST)
        LoginFailure.Unknown -> LoginScreenStep.Failed(LoginFailureReason.UNKNOWN)
    }.copy(restartsFromFirstStep = afterFirstStep)
}

/** M12: errors are worded by the bridge's own error kind first; no kind (older bridges) is the generic wording. */
private fun LoginErrorKind.toFailureReason(): LoginFailureReason = when (this) {
    LoginErrorKind.USER_INPUT -> LoginFailureReason.WRONG_INPUT
    LoginErrorKind.USER_ACCOUNT -> LoginFailureReason.ACCOUNT_REFUSED
    LoginErrorKind.ABANDONED -> LoginFailureReason.EXPIRED
    LoginErrorKind.REMOTE_LIMIT -> LoginFailureReason.RATE_LIMITED
    LoginErrorKind.UNSUPPORTED -> LoginFailureReason.BRIDGE_UNSUPPORTED
    LoginErrorKind.INTERNAL -> LoginFailureReason.BRIDGE_INTERNAL
    LoginErrorKind.UNKNOWN -> LoginFailureReason.BRIDGE_ERROR
}
