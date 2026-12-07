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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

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
        return startResults.removeFirst()
    }

    override suspend fun waitForStep(bridgeUrl: String, step: LoginStep.DisplayAndWait): BridgeResult<LoginStep> {
        waitCalls += step
        waitGate?.await()
        return waitResults.removeFirstOrNull() ?: awaitCancellation()
    }

    override suspend fun cancelLogin(bridgeUrl: String, loginProcessId: String): BridgeResult<Unit> {
        cancelCalls += loginProcessId
        return BridgeResult.Success(Unit)
    }

    override suspend fun logout(bridgeUrl: String, loginId: String): BridgeResult<Unit> {
        logoutCalls += loginId
        return logoutResult
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class LoginRunnerTest {
    private val api = FakeBridgeLoginApi()

    private fun TestScope.aRunner(maxTimeoutsInARow: Int = 10) = LoginRunner(
        api = api,
        bridgeUrl = BRIDGE,
        scope = backgroundScope,
        cleanupScope = backgroundScope,
        maxTimeoutsInARow = maxTimeoutsInARow,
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
    fun `a wait that times out asks again with the same step`() = runTest {
        val step = aDisplayStep()
        api.startResults += BridgeResult.Success(step)
        api.waitResults += BridgeResult.Failure(BridgeError.TimedOut)
        api.waitResults += BridgeResult.Failure(BridgeError.TimedOut)
        api.waitResults += BridgeResult.Success(aCompleteStep())
        val runner = aRunner()
        runner.start("qr", null)
        runCurrent()
        assertThat(api.waitCalls).containsExactly(step, step, step)
        assertThat(runner.state.value).isEqualTo(LoginProgress.Completed)
    }

    @Test
    fun `too many timeouts in a row end as expired`() = runTest {
        api.startResults += BridgeResult.Success(aDisplayStep())
        repeat(3) { api.waitResults += BridgeResult.Failure(BridgeError.TimedOut) }
        val runner = aRunner(maxTimeoutsInARow = 2)
        runner.start("qr", null)
        runCurrent()
        assertThat(runner.state.value).isEqualTo(LoginProgress.Failed(LoginFailure.Expired))
    }

    @Test
    fun `a failure to start is reported`() = runTest {
        api.startResults += BridgeResult.Failure(BridgeError.Unauthorised)
        val runner = aRunner()
        runner.start("qr", null)
        runCurrent()
        assertThat(runner.state.value).isEqualTo(LoginProgress.Failed(LoginFailure.SignInRefused))
    }

    @Test
    fun `a step Stonechat cannot run yet is reported by type`() = runTest {
        api.startResults += BridgeResult.Success(
            LoginStep.UserInput(loginId = "p", stepId = "s", txnId = null, instructions = null, fields = emptyList(), canCancel = true)
        )
        val runner = aRunner()
        runner.start("password", null)
        runCurrent()
        assertThat(runner.state.value).isEqualTo(LoginProgress.StepNotSupported("user_input"))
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
