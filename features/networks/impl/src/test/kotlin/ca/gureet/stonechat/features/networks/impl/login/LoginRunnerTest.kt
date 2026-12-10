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
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import timber.log.Timber

private const val BRIDGE = "https://bridges.example.org/whatsapp"

internal fun aDisplayStep(
    loginId: String = "process-1",
    stepId: String = "qr",
    data: String? = "fake-qr-data",
    type: DisplayType = DisplayType.QR,
) = LoginStep.DisplayAndWait(
    loginId = loginId,
    stepId = stepId,
    txnId = null,
    instructions = null,
    displayType = type,
    rawDisplayType = type.name.lowercase(),
    data = data,
    imageUrl = null,
    canCancel = true,
)

internal fun aCompleteStep(loginId: String = "process-1") =
    LoginStep.Complete(loginId = loginId, stepId = "complete", txnId = null, instructions = null, userLoginId = "login-1")

/** Answers each call from a queue. An empty wait queue suspends until cancelled, like a bridge where nobody acts. */
internal class FakeBridgeLoginApi : BridgeLoginApi {
    val startResults = ArrayDeque<BridgeResult<LoginStep>>()
    val waitResults = ArrayDeque<BridgeResult<LoginStep>>()
    var waitGate: CompletableDeferred<Unit>? = null
    val startCalls = mutableListOf<Pair<String, String?>>()
    val waitCalls = mutableListOf<LoginStep.DisplayAndWait>()
    val cancelCalls = mutableListOf<String>()
    val logoutCalls = mutableListOf<String>()
    var logoutResult: BridgeResult<Unit> = BridgeResult.Success(Unit)

    override suspend fun startLogin(bridgeUrl: String, flowId: String, existingLoginId: String?): BridgeResult<LoginStep> {
        startCalls += flowId to existingLoginId
        startGate?.await()
        return startResults.removeFirst()
    }

    override suspend fun waitForStep(bridgeUrl: String, step: LoginStep.DisplayAndWait): BridgeResult<LoginStep> {
        waitCalls += step
        waitGate?.await()
        return waitResults.removeFirstOrNull() ?: awaitCancellation()
    }

    var cancelBehaviour: () -> BridgeResult<Unit> = { BridgeResult.Success(Unit) }

    /** When set, startLogin() waits for it. */
    var startGate: CompletableDeferred<Unit>? = null

    /** M15 audit: when set, cancelLogin() waits for it, like a bridge that is slow to end a process. */
    var cancelGate: CompletableDeferred<Unit>? = null

    override suspend fun cancelLogin(bridgeUrl: String, loginProcessId: String): BridgeResult<Unit> {
        cancelCalls += loginProcessId
        cancelGate?.await()
        return cancelBehaviour()
    }

    override suspend fun logout(bridgeUrl: String, loginId: String): BridgeResult<Unit> {
        logoutCalls += loginId
        return logoutResult
    }

    // M12: forms. An empty queue suspends until cancelled, like a bridge that has not answered yet.
    val submitResults = ArrayDeque<BridgeResult<LoginStep>>()
    val submitCalls = mutableListOf<Pair<LoginStep.UserInput, Map<String, String>>>()
    var submitGate: CompletableDeferred<Unit>? = null
    val cancelStepResults = ArrayDeque<BridgeResult<LoginStep>>()
    val cancelStepCalls = mutableListOf<LoginStep>()

    override suspend fun submitUserInput(bridgeUrl: String, step: LoginStep.UserInput, values: Map<String, String>): BridgeResult<LoginStep> {
        submitCalls += step to values
        submitGate?.await()
        return submitResults.removeFirstOrNull() ?: awaitCancellation()
    }

    override suspend fun cancelStep(bridgeUrl: String, step: LoginStep): BridgeResult<LoginStep> {
        cancelStepCalls += step
        return cancelStepResults.removeFirstOrNull() ?: awaitCancellation()
    }

    // M15: web sign-ins. An empty queue suspends until cancelled.
    val cookieSubmitResults = ArrayDeque<BridgeResult<LoginStep>>()
    val cookieSubmitCalls = mutableListOf<Pair<LoginStep.Cookies, Map<String, String>>>()

    override suspend fun submitCookies(bridgeUrl: String, step: LoginStep.Cookies, values: Map<String, String>): BridgeResult<LoginStep> {
        cookieSubmitCalls += step to values
        return cookieSubmitResults.removeFirstOrNull() ?: awaitCancellation()
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class LoginRunnerTest {
    private val api = FakeBridgeLoginApi()

    private var completedCount = 0

    /**
     * A scope on the test's scheduler, apart from the test's own job. Used for the screen, and for the clean-up scope,
     * which outlives the screen as the session scope does. Not the test's background scope: the start call runs in the
     * clean-up scope, and advanceUntilIdle() does not run background work.
     */
    private fun TestScope.aScreenScope() = CoroutineScope(StandardTestDispatcher(testScheduler) + SupervisorJob())

    private fun TestScope.aRunner(
        maxTimeoutsInARow: Int = 10,
        maxWaitCalls: Int = 60,
        minWaitIntervalMs: Long = 2_000,
        screenScope: CoroutineScope = aScreenScope(),
        cleanupScope: CoroutineScope = aScreenScope(),
    ) = LoginRunner(
        api = api,
        bridgeUrl = BRIDGE,
        scope = screenScope,
        cleanupScope = cleanupScope,
        maxTimeoutsInARow = maxTimeoutsInARow,
        maxWaitCalls = maxWaitCalls,
        minWaitIntervalMs = minWaitIntervalMs,
        clock = { testScheduler.currentTime },
        onCompleted = { completedCount++ },
    )

    @Test
    fun `a QR step is shown, and a new QR code replaces it`() = runTest {
        val first = aDisplayStep(data = "fake-qr-1")
        val second = aDisplayStep(data = "fake-qr-2")
        api.startResults += BridgeResult.Success(first)
        api.waitResults += BridgeResult.Success(second)
        val gate = CompletableDeferred<Unit>()
        val runner = aRunner()
        runner.start("qr", null)
        assertThat(runner.state.value).isEqualTo(LoginProgress.Starting)
        api.waitGate = gate
        runCurrent()
        assertThat(runner.state.value).isEqualTo(LoginProgress.Waiting(first))
        gate.complete(Unit)
        runCurrent()
        assertThat(runner.state.value).isEqualTo(LoginProgress.Waiting(second))
        advanceUntilIdle()
        assertThat(api.waitCalls).containsExactly(first, second).inOrder()
    }

    @Test
    fun `a completed login reports Completed and is not cancelled on leaving`() = runTest {
        api.startResults += BridgeResult.Success(aDisplayStep())
        api.waitResults += BridgeResult.Success(aCompleteStep())
        val runner = aRunner()
        runner.start("qr", null)
        runCurrent()
        assertThat(runner.state.value).isEqualTo(LoginProgress.Completed)
        runner.abandon()
        runCurrent()
        assertThat(api.cancelCalls).isEmpty()
        assertThat(runner.state.value).isEqualTo(LoginProgress.Completed)
    }

    @Test
    fun `leaving while waiting cancels the login process on the bridge`() = runTest {
        api.startResults += BridgeResult.Success(aDisplayStep(loginId = "process-9"))
        val runner = aRunner()
        runner.start("qr", null)
        runCurrent()
        assertThat(runner.state.value).isInstanceOf(LoginProgress.Waiting::class.java)
        runner.abandon()
        runCurrent()
        assertThat(api.cancelCalls).containsExactly("process-9")
        assertThat(runner.state.value).isEqualTo(LoginProgress.Idle)
        // A second abandon does not cancel twice.
        runner.abandon()
        runCurrent()
        assertThat(api.cancelCalls).hasSize(1)
    }

    @Test
    fun `the process is ended on the bridge even when the screen's scope is already gone`() = runTest {
        api.startResults += BridgeResult.Success(aDisplayStep(loginId = "process-3"))
        val screen = aScreenScope()
        val runner = aRunner(screenScope = screen)
        runner.start("qr", null)
        runCurrent()
        // The screen goes away: its scope is cancelled before anyone calls abandon().
        screen.cancel()
        runCurrent()
        assertThat(api.cancelCalls).containsExactly("process-3")
    }

    @Test
    fun `a failing cancel call does not break the cleanup scope`() = runTest {
        api.startResults += BridgeResult.Success(aDisplayStep(loginId = "process-1"))
        api.startResults += BridgeResult.Success(aDisplayStep(loginId = "process-2"))
        api.cancelBehaviour = { error("bridge client bug") }
        val runner = aRunner()
        runner.start("qr", null)
        runCurrent()
        runner.abandon()
        runCurrent()
        // The cleanup scope still works for the next login.
        runner.start("qr", null)
        runCurrent()
        runner.abandon()
        runCurrent()
        assertThat(api.cancelCalls).containsExactly("process-1", "process-2").inOrder()
    }

    @Test
    fun `leaving while the login is still starting ends the process once the bridge answers, and waits for nothing`() = runTest {
        api.startResults += BridgeResult.Success(aDisplayStep(loginId = "process-5"))
        api.startGate = CompletableDeferred()
        val runner = aRunner()
        runner.start("qr", null)
        runCurrent()
        runner.abandon()
        runCurrent()
        // The bridge has not answered yet: nothing to end so far.
        assertThat(api.cancelCalls).isEmpty()
        api.startGate?.complete(Unit)
        advanceUntilIdle()
        assertThat(runner.state.value).isEqualTo(LoginProgress.Idle)
        assertThat(api.waitCalls).isEmpty()
        // The bridge opened the process before it answered: it is ended, once.
        assertThat(api.cancelCalls).containsExactly("process-5")
    }

    @Test
    fun `starting again while the first start is in flight ends the first process when it answers`() = runTest {
        api.startResults += BridgeResult.Success(aDisplayStep(loginId = "process-1"))
        api.startResults += BridgeResult.Success(aDisplayStep(loginId = "process-2"))
        api.startGate = CompletableDeferred()
        val runner = aRunner()
        runner.start("qr", null)
        runCurrent()
        runner.start("qr", null)
        runCurrent()
        api.startGate?.complete(Unit)
        advanceUntilIdle()
        assertThat(api.cancelCalls).containsExactly("process-1")
        assertThat(runner.state.value).isEqualTo(LoginProgress.Waiting(aDisplayStep(loginId = "process-2")))
    }

    @Test
    fun `leaving while a start is in flight that then fails or completes ends nothing`() = runTest {
        api.startResults += BridgeResult.Failure(BridgeError.Unreachable)
        api.startResults += BridgeResult.Success(aCompleteStep())
        api.startGate = CompletableDeferred()
        val runner = aRunner()
        runner.start("qr", null)
        runCurrent()
        runner.abandon()
        runner.start("qr", null)
        runCurrent()
        runner.abandon()
        api.startGate?.complete(Unit)
        advanceUntilIdle()
        assertThat(api.startCalls).hasSize(2)
        assertThat(api.cancelCalls).isEmpty()
    }

    @Test
    fun `a start call that throws is reported, and the clean-up scope still works`() = runTest {
        val cleanup = aScreenScope()
        val throwing = object : BridgeLoginApi by api {
            override suspend fun startLogin(bridgeUrl: String, flowId: String, existingLoginId: String?): BridgeResult<LoginStep> =
                error("bridge client bug")
        }
        val runner = LoginRunner(throwing, BRIDGE, aScreenScope(), cleanup, clock = { testScheduler.currentTime })
        runner.start("qr", null)
        advanceUntilIdle()
        assertThat(runner.state.value).isEqualTo(LoginProgress.Failed(LoginFailure.Unknown))
        assertThat(cleanup.isActive).isTrue()
    }

    @Test
    fun `a completed login tells its owner at once, and only then`() = runTest {
        api.startResults += BridgeResult.Success(aDisplayStep())
        api.startResults += BridgeResult.Failure(BridgeError.Unreachable)
        api.waitResults += BridgeResult.Success(aCompleteStep())
        val runner = aRunner()
        runner.start("qr", null)
        advanceUntilIdle()
        assertThat(runner.state.value).isEqualTo(LoginProgress.Completed)
        assertThat(completedCount).isEqualTo(1)
        runner.start("qr", null)
        advanceUntilIdle()
        assertThat(runner.state.value).isEqualTo(LoginProgress.Failed(LoginFailure.CannotReach))
        assertThat(completedCount).isEqualTo(1)
    }

    @Test
    fun `a wait that times out asks again with the same step, after a pause`() = runTest {
        val step = aDisplayStep()
        api.startResults += BridgeResult.Success(step)
        api.waitResults += BridgeResult.Failure(BridgeError.TimedOut)
        api.waitResults += BridgeResult.Failure(BridgeError.TimedOut)
        api.waitResults += BridgeResult.Success(aCompleteStep())
        val runner = aRunner()
        runner.start("qr", null)
        runCurrent()
        // The fake answers at once: the next wait waits for the minimum interval.
        assertThat(api.waitCalls).hasSize(1)
        advanceTimeBy(1_999)
        assertThat(api.waitCalls).hasSize(1)
        advanceUntilIdle()
        assertThat(api.waitCalls).containsExactly(step, step, step)
        assertThat(runner.state.value).isEqualTo(LoginProgress.Completed)
        assertThat(testScheduler.currentTime).isAtLeast(4_000)
    }

    @Test
    fun `a bridge that answers every wait at once with a new step is not called in a tight loop, and ends as expired`() = runTest {
        api.startResults += BridgeResult.Success(aDisplayStep(stepId = "qr-0"))
        repeat(100) { n -> api.waitResults += BridgeResult.Success(aDisplayStep(stepId = "qr-${n + 1}", data = "fake-qr-$n")) }
        val runner = aRunner(maxWaitCalls = 5)
        runner.start("qr", null)
        advanceUntilIdle()
        assertThat(api.waitCalls).hasSize(5)
        assertThat(testScheduler.currentTime).isAtLeast(4 * 2_000L)
        // Several different steps were shown, so "Try again" says it starts over.
        assertThat(runner.state.value).isEqualTo(LoginProgress.Failed(LoginFailure.Expired, afterFirstStep = true))
        // Ended on the bridge, once.
        assertThat(api.cancelCalls).containsExactly("process-1")
    }

    @Test
    fun `too many timeouts in a row end as expired, and end the process`() = runTest {
        api.startResults += BridgeResult.Success(aDisplayStep())
        repeat(3) { api.waitResults += BridgeResult.Failure(BridgeError.TimedOut) }
        val runner = aRunner(maxTimeoutsInARow = 2)
        runner.start("qr", null)
        advanceUntilIdle()
        assertThat(runner.state.value).isEqualTo(LoginProgress.Failed(LoginFailure.Expired))
        assertThat(api.cancelCalls).containsExactly("process-1")
    }

    @Test
    fun `a wait that fails for another reason is reported, and ends the process`() = runTest {
        api.startResults += BridgeResult.Success(aDisplayStep(loginId = "process-4"))
        api.waitResults += BridgeResult.Failure(BridgeError.Unreachable)
        val runner = aRunner()
        runner.start("qr", null)
        advanceUntilIdle()
        assertThat(runner.state.value).isEqualTo(LoginProgress.Failed(LoginFailure.CannotReach))
        assertThat(api.cancelCalls).containsExactly("process-4")
    }

    @Test
    fun `a process the bridge no longer knows is not cancelled`() = runTest {
        api.startResults += BridgeResult.Success(aDisplayStep())
        api.waitResults += BridgeResult.Failure(BridgeError.NotFound(null))
        val runner = aRunner()
        runner.start("qr", null)
        advanceUntilIdle()
        assertThat(runner.state.value).isEqualTo(LoginProgress.Failed(LoginFailure.Expired))
        runner.abandon()
        advanceUntilIdle()
        assertThat(api.cancelCalls).isEmpty()
    }

    @Test
    fun `a failure to start is reported`() = runTest {
        api.startResults += BridgeResult.Failure(BridgeError.Unauthorised)
        val runner = aRunner()
        runner.start("qr", null)
        runCurrent()
        assertThat(runner.state.value).isEqualTo(LoginProgress.Failed(LoginFailure.SignInRefused))
        assertThat(api.cancelCalls).isEmpty()
    }

    @Test
    fun `M12 a form step is shown as a form, and leaving it ends the process`() = runTest {
        val form = LoginStep.UserInput(loginId = "p", stepId = "s", txnId = null, instructions = null, fields = emptyList(), canCancel = true)
        api.startResults += BridgeResult.Success(form)
        val runner = aRunner()
        runner.start("password", null)
        runCurrent()
        assertThat(runner.state.value).isEqualTo(LoginProgress.NeedsInput(form))
        assertThat(api.cancelCalls).isEmpty()
        runner.abandon()
        runCurrent()
        assertThat(api.cancelCalls).containsExactly("p")
    }

    @Test
    fun `unknown steps are reported as not supported and their process ended`() = runTest {
        api.startResults += BridgeResult.Success(LoginStep.Unsupported(loginId = "p2", stepId = "s", txnId = null, instructions = null, type = "webauthn"))
        val runner = aRunner()
        runner.start("passkey", null)
        runCurrent()
        assertThat(runner.state.value).isEqualTo(LoginProgress.StepNotSupported("webauthn"))
        assertThat(api.cancelCalls).containsExactly("p2")
    }

    @Test
    fun `QR data too long to draw is not shown, and ends the process`() = runTest {
        api.startResults += BridgeResult.Success(aDisplayStep(data = "x".repeat(MAX_QR_DATA_CHARS + 1)))
        val runner = aRunner()
        runner.start("qr", null)
        runCurrent()
        assertThat(runner.state.value).isEqualTo(LoginProgress.Failed(LoginFailure.NotSupported))
        assertThat(api.waitCalls).isEmpty()
        assertThat(api.cancelCalls).containsExactly("process-1")
    }

    @Test
    fun `QR data that ZXing would draw wrongly is not shown, and Latin-1 data is`() = runTest {
        api.startResults += BridgeResult.Success(aDisplayStep(loginId = "process-1", data = "fake-qr-\u6F22"))
        api.startResults += BridgeResult.Success(aDisplayStep(loginId = "process-2", data = "fake-qr-\u00E9"))
        val runner = aRunner()
        runner.start("qr", null)
        runCurrent()
        assertThat(runner.state.value).isEqualTo(LoginProgress.Failed(LoginFailure.NotSupported))
        runner.start("qr", null)
        runCurrent()
        assertThat(runner.state.value).isInstanceOf(LoginProgress.Waiting::class.java)
        assertThat(isDrawableQrData("x".repeat(MAX_QR_DATA_CHARS))).isTrue()
        assertThat(isDrawableQrData("x".repeat(MAX_QR_DATA_CHARS + 1))).isFalse()
    }

    @Test
    fun `no QR data, code or bridge message reaches the log`() = runTest {
        val lines = mutableListOf<String>()
        val tree = object : Timber.Tree() {
            override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
                lines += message
            }
        }
        Timber.plant(tree)
        try {
            api.startResults += BridgeResult.Success(aDisplayStep(data = "fake-secret-qr"))
            api.startResults += BridgeResult.Success(aDisplayStep(data = "fake-secret-code", type = DisplayType.CODE))
            api.startResults += BridgeResult.Failure(BridgeError.ServerError(500, "M_UNKNOWN", "fake-secret-message"))
            api.waitResults += BridgeResult.Failure(BridgeError.BadStep("M_BAD_STEP", "fake-secret-step-message"))
            val runner = aRunner()
            runner.start("qr", null)
            runCurrent()
            runner.start("code", null)
            advanceUntilIdle()
            runner.start("qr", null)
            advanceUntilIdle()
        } finally {
            Timber.uproot(tree)
        }
        assertThat(lines).isNotEmpty()
        for (line in lines) {
            assertThat(line).doesNotContain("fake-secret")
        }
    }

    @Test
    fun `a long code that is not a QR code is shown`() = runTest {
        api.startResults += BridgeResult.Success(aDisplayStep(data = "x".repeat(MAX_QR_DATA_CHARS + 1), type = DisplayType.CODE))
        val runner = aRunner()
        runner.start("code", null)
        runCurrent()
        assertThat(runner.state.value).isInstanceOf(LoginProgress.Waiting::class.java)
    }

    @Test
    fun `retry starts the same flow again, for the same existing login`() = runTest {
        api.startResults += BridgeResult.Failure(BridgeError.Unreachable)
        api.startResults += BridgeResult.Success(aDisplayStep())
        val runner = aRunner()
        runner.start("qr", "login-1")
        runCurrent()
        assertThat(runner.state.value).isEqualTo(LoginProgress.Failed(LoginFailure.CannotReach))
        runner.retry()
        runCurrent()
        assertThat(api.startCalls).containsExactly("qr" to "login-1", "qr" to "login-1").inOrder()
        assertThat(runner.state.value).isInstanceOf(LoginProgress.Waiting::class.java)
    }

    @Test
    fun `starting again ends the open process first`() = runTest {
        api.startResults += BridgeResult.Success(aDisplayStep(loginId = "process-1"))
        api.startResults += BridgeResult.Success(aDisplayStep(loginId = "process-2"))
        val runner = aRunner()
        runner.start("qr", null)
        runCurrent()
        runner.start("qr", null)
        runCurrent()
        assertThat(api.cancelCalls).containsExactly("process-1")
        assertThat(runner.state.value).isEqualTo(LoginProgress.Waiting(aDisplayStep(loginId = "process-2")))
    }

    @Test
    fun `bridge messages are shortened`() {
        val failure = BridgeError.ServerError(500, "M_UNKNOWN", "x".repeat(1000)).toLoginFailure()
        assertThat((failure as LoginFailure.Bridge).message).hasLength(300)
    }

    @Test
    fun `the QR data never appears in the step's text form`() {
        assertThat(aDisplayStep(data = "fake-secret-qr").toString()).doesNotContain("fake-secret-qr")
    }
}
