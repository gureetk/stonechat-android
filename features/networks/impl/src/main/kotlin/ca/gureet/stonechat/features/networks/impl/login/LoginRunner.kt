/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login

import ca.gureet.stonechat.features.networks.impl.client.BridgeError
import ca.gureet.stonechat.features.networks.impl.client.BridgeLoginApi
import ca.gureet.stonechat.features.networks.impl.client.BridgeResult
import ca.gureet.stonechat.features.networks.impl.client.LoginStep
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

private const val TAG = "StonechatBridges"

/** Where a login is. Holds the login's secret (QR data or code) only in memory; see [LoginStep.DisplayAndWait]. */
internal sealed interface LoginProgress {
    data object Idle : LoginProgress
    data object Starting : LoginProgress

    /** Show the step's QR code, code or emoji, and wait for the person to act on their phone. */
    data class Waiting(val step: LoginStep.DisplayAndWait) : LoginProgress

    /** The bridge asked for a step Stonechat cannot run yet: `user_input` (M12), `cookies` (M15) or another. */
    data class StepNotSupported(val stepType: String) : LoginProgress

    data object Completed : LoginProgress

    data class Failed(val reason: LoginFailure) : LoginProgress
}

internal sealed interface LoginFailure {
    data object CannotReach : LoginFailure
    data object SignInRefused : LoginFailure
    data object NotAllowed : LoginFailure

    /** The bridge forgot the login, or the person took too long. */
    data object Expired : LoginFailure

    /** The flow needs something Stonechat cannot do. */
    data object NotSupported : LoginFailure

    /** The bridge's own error text, shortened. Shown as is: it comes from a bridge on the user's own server. */
    data class Bridge(val message: String?) : LoginFailure

    data object Unknown : LoginFailure
}

internal fun BridgeError.toLoginFailure(): LoginFailure = when (this) {
    BridgeError.Unreachable, BridgeError.TimedOut -> LoginFailure.CannotReach
    BridgeError.Unauthorised -> LoginFailure.SignInRefused
    is BridgeError.NotAllowed -> LoginFailure.NotAllowed
    is BridgeError.NotFound -> LoginFailure.Expired
    is BridgeError.MissingCapability, BridgeError.NotSupported -> LoginFailure.NotSupported
    is BridgeError.BadStep -> LoginFailure.Bridge(message?.take(MAX_BRIDGE_MESSAGE))
    is BridgeError.ServerError -> LoginFailure.Bridge(message?.take(MAX_BRIDGE_MESSAGE))
    BridgeError.MalformedAnswer, BridgeError.RefusedRequest -> LoginFailure.Unknown
}

private const val MAX_BRIDGE_MESSAGE = 300

/**
 * Runs one login on one bridge: starts it, shows each display-and-wait step and waits for the bridge to move on, until
 * the login is complete, fails, or reaches a step Stonechat cannot run.
 *
 * - A wait that times out ([BridgeError.TimedOut]) is asked again with the same step (its `txn_id` makes that safe),
 *   up to [maxTimeoutsInARow] times in a row.
 * - A new display-and-wait step replaces the shown one: WhatsApp refreshes its QR code this way.
 * - [abandon] stops the wait and, unless the login completed, ends the login process on the bridge from [cleanupScope],
 *   which outlives the screen.
 *
 * Nothing is logged except the step's type and the outcome. The QR data and codes are never logged.
 */
internal class LoginRunner(
    private val api: BridgeLoginApi,
    private val bridgeUrl: String,
    private val scope: CoroutineScope,
    private val cleanupScope: CoroutineScope,
    private val maxTimeoutsInARow: Int = 10,
) {
    private val progress = MutableStateFlow<LoginProgress>(LoginProgress.Idle)
    val state: StateFlow<LoginProgress> = progress.asStateFlow()

    private var job: Job? = null

    /** The login process the bridge has open for us, until it completes. Ended by [abandon]. */
    @Volatile
    private var openProcessId: String? = null

    private var lastStart: Pair<String, String?>? = null

    fun start(flowId: String, existingLoginId: String?) {
        endOpenProcess()
        job?.cancel()
        lastStart = flowId to existingLoginId
        progress.value = LoginProgress.Starting
        job = scope.launch { run(flowId, existingLoginId) }
    }

    /** Starts the same flow again, after a failure or an expired code. */
    fun retry() {
        val (flowId, existingLoginId) = lastStart ?: return
        start(flowId, existingLoginId)
    }

    /** Stops waiting and ends the login process on the bridge, unless it completed. Safe to call more than once. */
    fun abandon() {
        job?.cancel()
        job = null
        endOpenProcess()
        if (progress.value !is LoginProgress.Completed) progress.value = LoginProgress.Idle
    }

    private fun endOpenProcess() {
        val processId = openProcessId ?: return
        openProcessId = null
        cleanupScope.launch {
            withContext(NonCancellable) {
                val result = api.cancelLogin(bridgeUrl, processId)
                Timber.tag(TAG).d("login cancelled: ${if (result is BridgeResult.Success) "ok" else "failed"}")
            }
        }
    }

    private suspend fun run(flowId: String, existingLoginId: String?) {
        var result = api.startLogin(bridgeUrl, flowId, existingLoginId)
        var timeoutsInARow = 0
        while (true) {
            val step = when (val current = result) {
                is BridgeResult.Success -> current.value
                is BridgeResult.Failure -> {
                    Timber.tag(TAG).d("login failed: ${current.error.javaClass.simpleName}")
                    progress.value = LoginProgress.Failed(current.error.toLoginFailure())
                    return
                }
            }
            openProcessId = step.loginId
            when (step) {
                is LoginStep.DisplayAndWait -> {
                    if ((progress.value as? LoginProgress.Waiting)?.step != step) {
                        Timber.tag(TAG).d("login step: display_and_wait ${step.displayType}")
                        progress.value = LoginProgress.Waiting(step)
                    }
                    val next = api.waitForStep(bridgeUrl, step)
                    if (next is BridgeResult.Failure && next.error == BridgeError.TimedOut) {
                        timeoutsInARow++
                        if (timeoutsInARow > maxTimeoutsInARow) {
                            progress.value = LoginProgress.Failed(LoginFailure.Expired)
                            return
                        }
                        // Nobody has acted yet. Ask again with the same step.
                        result = BridgeResult.Success(step)
                    } else {
                        timeoutsInARow = 0
                        result = next
                    }
                }
                is LoginStep.Complete -> {
                    openProcessId = null
                    Timber.tag(TAG).d("login step: complete")
                    progress.value = LoginProgress.Completed
                    return
                }
                is LoginStep.UserInput -> return notSupported("user_input")
                is LoginStep.Cookies -> return notSupported("cookies")
                is LoginStep.Unsupported -> return notSupported(step.type)
            }
        }
    }

    private fun notSupported(type: String) {
        Timber.tag(TAG).d("login step not supported yet: $type")
        progress.value = LoginProgress.StepNotSupported(type)
    }
}
