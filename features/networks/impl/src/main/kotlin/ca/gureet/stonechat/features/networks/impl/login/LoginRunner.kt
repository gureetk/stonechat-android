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
import ca.gureet.stonechat.features.networks.impl.client.DisplayType
import ca.gureet.stonechat.features.networks.impl.client.LoginStep
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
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
 * The most characters of QR data shown. A QR code holds at most 2,953 bytes (version 40, the lowest error correction,
 * which ZXing uses by default). Element's `QrCodeImage` gives ZXing no character set, so ZXing writes ISO-8859-1, one
 * byte per character, whatever the text (the owner's second audit ran ZXing 3.5.4 on 2,953 ASCII, Latin-1, emoji and
 * Kanji characters: all drew, 2,954 threw). Longer data cannot be drawn, and would throw inside the composition.
 */
internal const val MAX_QR_DATA_CHARS = 2_953

/**
 * QR data that ZXing can draw as it is. A character beyond ISO-8859-1 would be drawn as "?", a code that cannot work,
 * so such data is refused instead. Bridges send ASCII (WhatsApp and Signal do).
 */
internal fun isDrawableQrData(data: String?): Boolean = data != null && data.length <= MAX_QR_DATA_CHARS && data.all { it <= '\u00FF' }

/**
 * Runs one login on one bridge: starts it, shows each display-and-wait step and waits for the bridge to move on, until
 * the login is complete, fails, or reaches a step Stonechat cannot run.
 *
 * - A wait that times out ([BridgeError.TimedOut]) is asked again with the same step (its `txn_id` makes that safe),
 *   up to [maxTimeoutsInARow] times in a row.
 * - A new display-and-wait step replaces the shown one: WhatsApp refreshes its QR code this way.
 * - Two waits start at least [minWaitIntervalMs] apart, so a bridge or proxy that answers at once is not called in a
 *   tight loop, and one login makes at most [maxWaitCalls] waits before it ends as expired.
 * - Whenever a run ends without completing (it failed, reached a step Stonechat cannot run, or was stopped by [abandon]
 *   or a new [start]), the login process it opened is ended on the bridge from [cleanupScope], which outlives the screen.
 *   The bridge opens the process before it answers the start call, so that call runs in [cleanupScope] too: a run
 *   stopped while it is in flight ends the process once the answer arrives.
 *
 * Nothing is logged except the step's type and the outcome. The QR data and codes are never logged.
 */
internal class LoginRunner(
    private val api: BridgeLoginApi,
    private val bridgeUrl: String,
    private val scope: CoroutineScope,
    private val cleanupScope: CoroutineScope,
    private val maxTimeoutsInARow: Int = 10,
    private val maxWaitCalls: Int = 60,
    private val minWaitIntervalMs: Long = 2_000,
    /** Milliseconds from any fixed point. Tests pass the test scheduler's virtual time. */
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
    /**
     * Called from the runner itself when the login completes, not from the screen: the screen does not recompose while
     * the app is in the background, which is where a pairing-code login usually completes.
     */
    private val onCompleted: () -> Unit = {},
) {
    private val progress = MutableStateFlow<LoginProgress>(LoginProgress.Idle)
    val state: StateFlow<LoginProgress> = progress.asStateFlow()

    private var job: Job? = null

    private var lastStart: Pair<String, String?>? = null

    fun start(flowId: String, existingLoginId: String?) {
        // Stopping the previous run ends its login process (see run()).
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

    /** Stops waiting, which ends the login process on the bridge unless it completed. Safe to call more than once. */
    fun abandon() {
        job?.cancel()
        job = null
        if (progress.value !is LoginProgress.Completed) progress.value = LoginProgress.Idle
    }

    private fun endProcess(processId: String) {
        cleanupScope.launch {
            withContext(NonCancellable) {
                val ok = try {
                    api.cancelLogin(bridgeUrl, processId) is BridgeResult.Success
                } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                    // Never let a failed clean-up take down the session's scope.
                    false
                }
                Timber.tag(TAG).d("login cancelled: ${if (ok) "ok" else "failed"}")
            }
        }
    }

    /**
     * Starts the login in [cleanupScope], so that the answer is never lost: if this run is stopped while the call is in
     * flight, the process the bridge opened is ended as soon as the answer comes.
     */
    private suspend fun startProcess(flowId: String, existingLoginId: String?): BridgeResult<LoginStep>? {
        val started: Deferred<BridgeResult<LoginStep>?> = cleanupScope.async {
            try {
                api.startLogin(bridgeUrl, flowId, existingLoginId)
            } catch (e: CancellationException) {
                throw e
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                // Never let a bug here fail the session's scope.
                Timber.tag(TAG).d("login failed to start: ${e.javaClass.simpleName}")
                null
            }
        }
        return try {
            started.await()
        } catch (e: CancellationException) {
            cleanupScope.launch {
                val step = (started.await() as? BridgeResult.Success)?.value
                if (step != null && step !is LoginStep.Complete) endProcess(step.loginId)
            }
            throw e
        }
    }

    private suspend fun run(flowId: String, existingLoginId: String?) {
        // The login process the bridge has open for this run. Ended in `finally` unless the login completed.
        var openProcessId: String? = null
        try {
            var result = startProcess(flowId, existingLoginId) ?: return fail(LoginFailure.Unknown, "login failed: start")
            var timeoutsInARow = 0
            var waitCalls = 0
            var lastWaitAt: Long? = null
            while (true) {
                val step = when (val current = result) {
                    is BridgeResult.Success -> current.value
                    is BridgeResult.Failure -> {
                        // The bridge no longer knows the process: nothing to end.
                        if (current.error is BridgeError.NotFound) openProcessId = null
                        return fail(current.error.toLoginFailure(), "login failed: ${current.error.javaClass.simpleName}")
                    }
                }
                openProcessId = step.loginId
                when (step) {
                    is LoginStep.DisplayAndWait -> {
                        if (step.displayType == DisplayType.QR && !step.data.isNullOrEmpty() && !isDrawableQrData(step.data)) {
                            return fail(LoginFailure.NotSupported, "login failed: QR data cannot be drawn")
                        }
                        if ((progress.value as? LoginProgress.Waiting)?.step != step) {
                            Timber.tag(TAG).d("login step: display_and_wait ${step.displayType}")
                            progress.value = LoginProgress.Waiting(step)
                        }
                        if (waitCalls >= maxWaitCalls) return fail(LoginFailure.Expired, "login expired: too many waits")
                        lastWaitAt?.let { last ->
                            val pause = last + minWaitIntervalMs - clock()
                            if (pause > 0) delay(pause)
                        }
                        lastWaitAt = clock()
                        waitCalls++
                        val next = api.waitForStep(bridgeUrl, step)
                        if (next is BridgeResult.Failure && next.error == BridgeError.TimedOut) {
                            timeoutsInARow++
                            if (timeoutsInARow > maxTimeoutsInARow) return fail(LoginFailure.Expired, "login expired: no answer")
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
                        onCompleted()
                        return
                    }
                    is LoginStep.UserInput -> return notSupported("user_input")
                    is LoginStep.Cookies -> return notSupported("cookies")
                    is LoginStep.Unsupported -> return notSupported(step.type)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            // Never let a bug here crash the screen.
            fail(LoginFailure.Unknown, "login failed: ${e.javaClass.simpleName}")
        } finally {
            openProcessId?.let(::endProcess)
        }
    }

    private fun fail(failure: LoginFailure, logLine: String) {
        Timber.tag(TAG).d(logLine)
        progress.value = LoginProgress.Failed(failure)
    }

    private fun notSupported(type: String) {
        Timber.tag(TAG).d("login step not supported yet: $type")
        progress.value = LoginProgress.StepNotSupported(type)
    }
}
