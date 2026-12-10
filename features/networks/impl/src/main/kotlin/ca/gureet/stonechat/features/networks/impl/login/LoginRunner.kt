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
import ca.gureet.stonechat.features.networks.impl.client.InputFieldType
import ca.gureet.stonechat.features.networks.impl.client.LoginErrorCodes
import ca.gureet.stonechat.features.networks.impl.client.LoginErrorKind
import ca.gureet.stonechat.features.networks.impl.client.LoginStep
import ca.gureet.stonechat.features.networks.impl.login.web.CookieLoginCollector
import ca.gureet.stonechat.features.networks.impl.login.web.WebFeatures
import ca.gureet.stonechat.features.networks.impl.login.web.checkCookieStep
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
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
import kotlinx.coroutines.withTimeoutOrNull
import timber.log.Timber

private const val TAG = "StonechatBridges"

/** M15 audit: how long a new run waits for the bridge to end the previous run's process. */
private const val CLEANUP_WAIT_MS = 5_000L

/** Where a login is. Holds the login's secrets (QR data, codes, typed answers) only in memory; see [LoginStep.DisplayAndWait]. */
internal sealed interface LoginProgress {
    data object Idle : LoginProgress
    data object Starting : LoginProgress

    /** Show the step's QR code, code or emoji, and wait for the person to act on their phone. */
    data class Waiting(val step: LoginStep.DisplayAndWait) : LoginProgress

    /**
     * M12: the bridge asks for a form. [prefill] holds the person's own non-secret answers from an earlier run of this
     * screen (a phone number, a username), by field ID. [restarted] is true for the first step of a run that "Try again"
     * started, so the screen can say that it signs in again from the start. [submitting] is true from the tap on
     * Continue (or Back) until the bridge has answered.
     */
    data class NeedsInput(
        val step: LoginStep.UserInput,
        val submitting: Boolean = false,
        val prefill: Map<String, String> = emptyMap(),
        val restarted: Boolean = false,
    ) : LoginProgress {
        override fun toString() = "NeedsInput(step=$step, submitting=$submitting, prefill=${prefill.size} values, restarted=$restarted)"
    }

    /**
     * M15: the bridge asks for a web sign-in. The screen shows the page, collects the values and hands them to
     * [LoginRunner.submitWeb]. [submitting] is true from that call until the bridge has answered. [restarted] as for
     * [NeedsInput].
     */
    data class NeedsWeb(
        val step: LoginStep.Cookies,
        val submitting: Boolean = false,
        val restarted: Boolean = false,
    ) : LoginProgress

    /** M15: a web sign-in Stonechat will not run (brief, decision 4). The login process has been ended. */
    data class WebRefused(val reason: WebRefusalReason) : LoginProgress

    /** The bridge asked for a step Stonechat cannot run: `webauthn`, `client_http` or another. */
    data class StepNotSupported(val stepType: String) : LoginProgress

    data object Completed : LoginProgress

    /** [afterFirstStep] is true when the login had gone past its first step, so "Try again" goes back further. */
    data class Failed(val reason: LoginFailure, val afterFirstStep: Boolean = false) : LoginProgress
}

internal sealed interface LoginFailure {
    data object CannotReach : LoginFailure
    data object SignInRefused : LoginFailure
    data object NotAllowed : LoginFailure

    /** The bridge forgot the login, or the person took too long (`abandoned`, a cancelled or timed-out process). */
    data object Expired : LoginFailure

    /** The flow needs something Stonechat cannot do. */
    data object NotSupported : LoginFailure

    /**
     * The bridge's own error text, shortened, and its error kind (M12). Shown as is: it comes from a bridge on the user's
     * own server.
     */
    data class Bridge(val message: String?, val kind: LoginErrorKind = LoginErrorKind.UNKNOWN) : LoginFailure

    /** M12: `FI.MAU.BRIDGE.TOO_MANY_LOGINS`. */
    data class TooManyLogins(val message: String?) : LoginFailure

    /** M12: `FI.MAU.BRIDGE.LOGIN_LOST`: the bridge restarted while the login was open. */
    data object LoginLost : LoginFailure

    /** M12: `FI.MAU.BRIDGE.LOGIN_ALREADY_FINISHED`: an answer reached a login that had already finished. */
    data object AlreadyFinished : LoginFailure

    /** M12: a form's answer was sent and repeated, and no answer came back. It may have arrived. */
    data object AnswerLost : LoginFailure

    data object Unknown : LoginFailure
}

internal fun BridgeError.toLoginFailure(): LoginFailure {
    // Specific codes first (M12), then the bridge's error kind, then M4's mapping by error type.
    val errcode = when (this) {
        is BridgeError.ServerError -> errcode
        is BridgeError.BadStep -> errcode
        else -> null
    }
    when (errcode) {
        LoginErrorCodes.TOO_MANY_LOGINS -> return LoginFailure.TooManyLogins(bridgeMessage())
        LoginErrorCodes.LOGIN_LOST -> return LoginFailure.LoginLost
        LoginErrorCodes.LOGIN_ALREADY_FINISHED -> return LoginFailure.AlreadyFinished
        LoginErrorCodes.LOGIN_CANCELLED, LoginErrorCodes.LOGIN_TIMED_OUT -> return LoginFailure.Expired
    }
    return when (this) {
        BridgeError.Unreachable, BridgeError.TimedOut -> LoginFailure.CannotReach
        BridgeError.Unauthorised -> LoginFailure.SignInRefused
        is BridgeError.NotAllowed -> if (kind == LoginErrorKind.UNKNOWN) LoginFailure.NotAllowed else LoginFailure.Bridge(bridgeMessage(), kind)
        is BridgeError.NotFound -> when (kind) {
            LoginErrorKind.UNKNOWN, LoginErrorKind.ABANDONED -> LoginFailure.Expired
            else -> LoginFailure.Bridge(bridgeMessage(), kind)
        }
        is BridgeError.MissingCapability, BridgeError.NotSupported -> LoginFailure.NotSupported
        is BridgeError.BadStep -> LoginFailure.Bridge(bridgeMessage(), kind)
        is BridgeError.ServerError -> LoginFailure.Bridge(bridgeMessage(), kind)
        BridgeError.MalformedAnswer, BridgeError.RefusedRequest -> LoginFailure.Unknown
    }
}

private fun BridgeError.bridgeMessage(): String? = when (this) {
    is BridgeError.NotAllowed -> message
    is BridgeError.NotFound -> message
    is BridgeError.BadStep -> message
    is BridgeError.ServerError -> message
    is BridgeError.MissingCapability -> message
    else -> null
}?.take(MAX_BRIDGE_MESSAGE)

/**
 * M12: the answers kept for "Try again" (decision 4 of the brief): the person's own identifiers and choices, never a
 * password, code, token, captcha or a field of a type this version does not know.
 */
internal fun InputFieldType.isKeptForRetry(): Boolean = when (this) {
    InputFieldType.USERNAME, InputFieldType.PHONE_NUMBER, InputFieldType.EMAIL, InputFieldType.SELECT,
    InputFieldType.URL, InputFieldType.DOMAIN -> true
    InputFieldType.PASSWORD, InputFieldType.TWO_FACTOR_CODE, InputFieldType.TOKEN, InputFieldType.CAPTCHA_CODE,
    InputFieldType.UNKNOWN -> false
}

/**
 * M12: the values to send for a form, checked against its field list. IDs the step does not have are dropped, an empty
 * optional field is left out, and an empty required field refuses the whole submit (null). Values are sent as typed:
 * the bridge cleans and checks them itself (a phone number, a pattern).
 */
internal fun cleanFormValues(step: LoginStep.UserInput, values: Map<String, String>): Map<String, String>? {
    val cleaned = LinkedHashMap<String, String>()
    for (field in step.fields) {
        val value = values[field.id].orEmpty()
        if (value.isEmpty()) {
            if (!field.optional) return null
            continue
        }
        cleaned[field.id] = value
    }
    return cleaned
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
 * Runs one login on one bridge: starts it, shows each step, and carries on with the bridge's answer, until the login is
 * complete, fails, or reaches a step Stonechat cannot run.
 *
 * Display-and-wait steps (M4):
 * - A wait that times out ([BridgeError.TimedOut]) is asked again with the same step (its `txn_id` makes that safe),
 *   up to [maxTimeoutsInARow] times in a row.
 * - A new display-and-wait step replaces the shown one: WhatsApp refreshes its QR code this way.
 * - Two waits start at least [minWaitIntervalMs] apart, so a bridge or proxy that answers at once is not called in a
 *   tight loop, and one login makes at most [maxWaitCalls] waits before it ends as expired.
 *
 * Web sign-in steps (M15): a `cookies` step is checked first ([webCheck]); one Stonechat will not run is published as
 * [LoginProgress.WebRefused] and its process ended. Otherwise it is published as [LoginProgress.NeedsWeb] and the run
 * waits for [submitWeb]; the submit is repeated like a form's.
 *
 * Form steps (M12):
 * - A `user_input` step is published as [LoginProgress.NeedsInput], and the run waits for [submit], [goBack] or
 *   [abandon]. Each is taken once per step: a second tap does nothing.
 * - A submit that times out or cannot reach the bridge is repeated with the same step (the same `txn_id`, which the
 *   bridge answers with its earlier result), after each pause in [submitRepeatDelaysMs], then the run fails as
 *   [LoginFailure.AnswerLost].
 * - Any error answer to a submit is final: the bridge has ended the process ("errors from other methods are always
 *   treated as fatal"). [retry] starts a fresh process, and its forms are prefilled with the person's non-secret
 *   answers from the failed run ([isKeptForRetry]). Those answers live in this object only, until [start] or [abandon].
 *
 * Whenever a run ends without completing (it failed, reached a step Stonechat cannot run, or was stopped by [abandon]
 * or a new [start]), the login process it opened is ended on the bridge from [cleanupScope], which outlives the screen.
 * The bridge opens the process before it answers the start call, so that call runs in [cleanupScope] too: a run
 * stopped while it is in flight ends the process once the answer arrives.
 *
 * Nothing is logged except the step's type, field counts and the outcome. QR data, codes and typed answers never are.
 */
internal class LoginRunner(
    private val api: BridgeLoginApi,
    private val bridgeUrl: String,
    private val scope: CoroutineScope,
    private val cleanupScope: CoroutineScope,
    private val maxTimeoutsInARow: Int = 10,
    private val maxWaitCalls: Int = 60,
    private val minWaitIntervalMs: Long = 2_000,
    /** M12: the pauses before each repeat of a submit that got no answer. Its size is the number of repeats. */
    private val submitRepeatDelaysMs: List<Long> = listOf(1_000, 2_000, 4_000),
    /** Milliseconds from any fixed point. Tests pass the test scheduler's virtual time. */
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
    /**
     * Called from the runner itself when the login completes, not from the screen: the screen does not recompose while
     * the app is in the background, which is where a pairing-code login usually completes.
     */
    private val onCompleted: () -> Unit = {},
    /** M15: why a web sign-in step cannot run here, or null when it can. See [checkCookieStep]. */
    private val webCheck: (LoginStep.Cookies) -> WebRefusalReason? = { checkCookieStep(it, WebFeatures.ALL, isDebug = false) },
) {
    private val progress = MutableStateFlow<LoginProgress>(LoginProgress.Idle)
    val state: StateFlow<LoginProgress> = progress.asStateFlow()

    private var job: Job? = null

    private var lastStart: Pair<String, String?>? = null

    /** What the person did with the form on screen. Completed once per form step. */
    private var formAnswer: CompletableDeferred<FormAnswer>? = null

    /** M15: the values the web sign-in collected. Completed once per web step. */
    private var webAnswer: CompletableDeferred<WebAnswer>? = null

    /** The person's non-secret answers in this screen, by field ID, for the forms of a retried run. Memory only. */
    private val remembered = mutableMapOf<String, String>()

    fun start(flowId: String, existingLoginId: String?) {
        // Another way to sign in, or a new screen: earlier answers do not belong to it.
        remembered.clear()
        launchRun(flowId, existingLoginId, restarted = false)
    }

    /** Starts the same flow again from its first step, after a failure or an expired code. */
    fun retry() {
        val (flowId, existingLoginId) = lastStart ?: return
        launchRun(flowId, existingLoginId, restarted = true)
    }

    private fun launchRun(flowId: String, existingLoginId: String?, restarted: Boolean) {
        // Stopping the previous run ends its login process (see run()).
        val previous = job ?: stoppedJob
        stoppedJob = null
        previous?.cancel()
        formAnswer = null
        webAnswer = null
        lastStart = flowId to existingLoginId
        progress.value = LoginProgress.Starting
        job = scope.launch {
            // M15 audit (Neon 12): the bridge has ended the old process before the new one starts. The old run's
            // `finally` starts that call; wait for it, but not for ever (a bridge that does not answer).
            previous?.join()
            lastCleanup?.let { cleanup -> withTimeoutOrNull(CLEANUP_WAIT_MS) { cleanup.join() } }
            run(flowId, existingLoginId, restarted)
        }
    }

    /** The newest call that ends a login process on the bridge, so a new run can wait for it. */
    private var lastCleanup: Job? = null

    /** The run [abandon] stopped, whose `finally` may not have run yet. */
    private var stoppedJob: Job? = null

    /**
     * Sends the form on screen. Taken only while a form is shown and not already being sent, and only when every
     * required field has a value ([cleanFormValues]). Returns whether it was taken.
     */
    fun submit(values: Map<String, String>): Boolean {
        val current = progress.value as? LoginProgress.NeedsInput ?: return false
        val answer = formAnswer ?: return false
        if (current.submitting || answer.isCompleted) return false
        val cleaned = cleanFormValues(current.step, values) ?: return false
        progress.value = current.copy(submitting = true)
        answer.complete(FormAnswer.Submit(cleaned))
        return true
    }

    /** Goes back one step, when the form on screen allows it (`can_cancel`). Returns whether it was taken. */
    fun goBack(): Boolean {
        val current = progress.value as? LoginProgress.NeedsInput ?: return false
        val answer = formAnswer ?: return false
        if (current.submitting || answer.isCompleted || !current.step.canCancel) return false
        progress.value = current.copy(submitting = true)
        answer.complete(FormAnswer.GoBack)
        return true
    }

    /**
     * M15: sends what the web sign-in collected, by field ID. Taken only while a web step is shown and not already being
     * sent. IDs the step does not have and empty values are dropped; refused (false) when nothing is left or a required
     * field has no value. Never logged.
     */
    fun submitWeb(values: Map<String, String>): Boolean {
        val current = progress.value as? LoginProgress.NeedsWeb ?: return false
        val answer = webAnswer ?: return false
        if (current.submitting || answer.isCompleted) return false
        val cleaned = cleanWebValues(current.step, values) ?: return false
        progress.value = current.copy(submitting = true)
        answer.complete(WebAnswer(cleaned))
        return true
    }

    /**
     * Stops the login, which ends the login process on the bridge unless it completed, and forgets the answers kept for
     * a retry. Safe to call more than once. M15: leaving the web sign-in screen ends the login this way, as leaving the
     * QR code screen does.
     */
    fun abandon() {
        job?.cancel()
        if (job != null) stoppedJob = job
        job = null
        formAnswer = null
        webAnswer = null
        remembered.clear()
        if (progress.value !is LoginProgress.Completed) progress.value = LoginProgress.Idle
    }

    private fun endProcess(processId: String) {
        lastCleanup = cleanupScope.launch {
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

    @Suppress("CyclomaticComplexMethod", "LongMethod")
    private suspend fun run(flowId: String, existingLoginId: String?, restarted: Boolean) {
        // The login process the bridge has open for this run. Ended in `finally` unless the login completed.
        var openProcessId: String? = null
        // How many different steps this run has shown, for "Try again goes back to the first step".
        var stepsShown = 0
        var lastShownStepId: String? = null
        fun failRun(failure: LoginFailure, logLine: String) = fail(failure, logLine, afterFirstStep = stepsShown > 1)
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
                        return failRun(current.error.toLoginFailure(), "login failed: ${current.error.javaClass.simpleName}")
                    }
                }
                openProcessId = step.loginId
                if (step.stepId != lastShownStepId) {
                    stepsShown++
                    lastShownStepId = step.stepId
                }
                when (step) {
                    is LoginStep.DisplayAndWait -> {
                        if (step.displayType == DisplayType.QR && !step.data.isNullOrEmpty() && !isDrawableQrData(step.data)) {
                            return failRun(LoginFailure.NotSupported, "login failed: QR data cannot be drawn")
                        }
                        if ((progress.value as? LoginProgress.Waiting)?.step != step) {
                            Timber.tag(TAG).d("login step: display_and_wait ${step.displayType}")
                            progress.value = LoginProgress.Waiting(step)
                        }
                        if (waitCalls >= maxWaitCalls) return failRun(LoginFailure.Expired, "login expired: too many waits")
                        lastWaitAt?.let { last ->
                            val pause = last + minWaitIntervalMs - clock()
                            if (pause > 0) delay(pause)
                        }
                        lastWaitAt = clock()
                        waitCalls++
                        val next = api.waitForStep(bridgeUrl, step)
                        if (next is BridgeResult.Failure && next.error == BridgeError.TimedOut) {
                            timeoutsInARow++
                            if (timeoutsInARow > maxTimeoutsInARow) return failRun(LoginFailure.Expired, "login expired: no answer")
                            // Nobody has acted yet. Ask again with the same step.
                            result = BridgeResult.Success(step)
                        } else {
                            timeoutsInARow = 0
                            result = next
                        }
                    }
                    is LoginStep.UserInput -> {
                        timeoutsInARow = 0
                        val answer = CompletableDeferred<FormAnswer>()
                        formAnswer = answer
                        Timber.tag(TAG).d("login step: user_input, ${step.fields.size} fields, canCancel=${step.canCancel}")
                        progress.value = LoginProgress.NeedsInput(
                            step = step,
                            submitting = false,
                            prefill = prefillFor(step),
                            restarted = restarted && stepsShown == 1,
                        )
                        val action = answer.await()
                        formAnswer = null
                        result = when (action) {
                            is FormAnswer.Submit -> {
                                rememberAnswers(step, action.values)
                                submitWithRepeats { api.submitUserInput(bridgeUrl, step, action.values) }
                                    ?: return failRun(LoginFailure.AnswerLost, "login failed: no answer to a submit")
                            }
                            FormAnswer.GoBack -> {
                                Timber.tag(TAG).d("login step: back")
                                api.cancelStep(bridgeUrl, step)
                            }
                        }
                    }
                    is LoginStep.Complete -> {
                        openProcessId = null
                        Timber.tag(TAG).d("login step: complete")
                        progress.value = LoginProgress.Completed
                        onCompleted()
                        return
                    }
                    is LoginStep.Cookies -> {
                        timeoutsInARow = 0
                        webCheck(step)?.let { refusal ->
                            // The process is ended in `finally`.
                            Timber.tag(TAG).d("login step: cookies refused ($refusal)")
                            progress.value = LoginProgress.WebRefused(refusal)
                            return
                        }
                        val answer = CompletableDeferred<WebAnswer>()
                        webAnswer = answer
                        Timber.tag(TAG).d("login step: cookies, ${step.fields.size} fields, hidden=${step.hidden}")
                        progress.value = LoginProgress.NeedsWeb(step = step, restarted = restarted && stepsShown == 1)
                        val values = answer.await().values
                        webAnswer = null
                        result = submitWithRepeats { api.submitCookies(bridgeUrl, step, values) }
                            ?: return failRun(LoginFailure.AnswerLost, "login failed: no answer to a web submit")
                    }
                    is LoginStep.Unsupported -> return notSupported(step.type)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            // Never let a bug here crash the screen.
            failRun(LoginFailure.Unknown, "login failed: ${e.javaClass.simpleName}")
        } finally {
            openProcessId?.let(::endProcess)
        }
    }

    /**
     * Sends a form, and repeats it with the same step when no answer came (a timeout or a lost connection). Null when
     * every repeat went unanswered. An error answer is returned as it is: it is final.
     */
    private suspend fun submitWithRepeats(submit: suspend () -> BridgeResult<LoginStep>): BridgeResult<LoginStep>? {
        var repeats = 0
        while (true) {
            val result = submit()
            val error = (result as? BridgeResult.Failure)?.error
            if (error != BridgeError.TimedOut && error != BridgeError.Unreachable) return result
            if (repeats >= submitRepeatDelaysMs.size) return null
            Timber.tag(TAG).d("login submit: no answer (${if (error == BridgeError.TimedOut) "timed out" else "unreachable"}), repeating the same step")
            delay(submitRepeatDelaysMs[repeats])
            repeats++
        }
    }

    private fun rememberAnswers(step: LoginStep.UserInput, values: Map<String, String>) {
        step.fields.filter { it.type.isKeptForRetry() }.forEach { field ->
            values[field.id]?.let { remembered[field.id] = it }
        }
    }

    private fun prefillFor(step: LoginStep.UserInput): Map<String, String> = step.fields
        .filter { it.type.isKeptForRetry() }
        .mapNotNull { field -> remembered[field.id]?.let { field.id to it } }
        .toMap()

    private fun fail(failure: LoginFailure, logLine: String, afterFirstStep: Boolean = false) {
        Timber.tag(TAG).d(logLine)
        progress.value = LoginProgress.Failed(failure, afterFirstStep)
    }

    private fun notSupported(type: String) {
        Timber.tag(TAG).d("login step not supported yet: $type")
        progress.value = LoginProgress.StepNotSupported(type)
    }
}

/** M15: what a web sign-in collected. Login secrets: kept out of `toString`. */
private class WebAnswer(val values: Map<String, String>) {
    override fun toString() = "WebAnswer(${values.size} values)"
}

/**
 * M15: the values to send for a web step: only the step's field IDs, no empty values, none longer than
 * [CookieLoginCollector.MAX_VALUE_LENGTH] (M15 audit, nit 17: dropped, as the collector drops them). Null (refused) when
 * nothing is left or a required field has no value. Patterns are not checked again: they are advisory, and the bridge
 * makes the final call on the values.
 */
internal fun cleanWebValues(step: LoginStep.Cookies, values: Map<String, String>): Map<String, String>? {
    val cleaned = LinkedHashMap<String, String>()
    for (field in step.fields) {
        val value = values[field.id].orEmpty().takeIf { it.length <= CookieLoginCollector.MAX_VALUE_LENGTH }.orEmpty()
        if (value.isEmpty()) {
            if (field.required) return null
            continue
        }
        cleaned[field.id] = value
    }
    return cleaned.takeIf { it.isNotEmpty() }
}

/** What the person did with a form. The values are login secrets: kept out of `toString`. */
private sealed interface FormAnswer {
    class Submit(val values: Map<String, String>) : FormAnswer {
        override fun toString() = "Submit(${values.size} values)"
    }

    data object GoBack : FormAnswer
}
